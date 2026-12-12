package gokotlin.cli

import gokotlin.driver.Driver
import gokotlin.driver.GoBindings
import gokotlin.driver.LinePaths
import gokotlin.driver.ProjectConfig
import gokotlin.driver.verboseEnabled
import java.io.PrintStream
import java.nio.file.Path
import kotlin.system.exitProcess

/** Result of [Gokt.build]: exit code 0 ok, 1 project or compile errors (already printed to the err stream). */
class BuildOutcome(val exitCode: Int, val layout: ProjectLayout?, /** True when no input changed since the last build and `gen/` is intact: nothing was compiled (P-04). */ val skipped: Boolean = false)

/** The build API of `gokt`; the CLI and the e2e runner (S5-10) call it in process. */
object Gokt {
    /**
     * Compiles the Kotlin project that contains [cwd] into its `gen/` directory: binds the Go packages that the sources import (cached below
     * `build/gokt`), generates the stubs, compiles, writes the Go files. Diagnostics and the `bind cache hit|miss` lines go to [err]. With [debug] (S8-08) the `//line`
     * directives hold absolute paths (Delve and an IDE open the `.kt` from there); such files are machine specific and never committed.
     *
     * P-04: a successful build records a [BuildDigest] of its inputs; when the next build finds the same digest and an untouched `gen/` it does nothing (exit 0, [BuildOutcome.skipped],
     * no go build or vet either). [noCache] builds regardless. With [tests] (`gokt test`, P-45) the Kotlin tests are compiled too, to `_test.go` files next to the code they test; that is a different
     * build for the digest, so a build and a test build rebuild after each other. With [exportCheck] (`--export-check`, P-37, ADR-0030 #3) an exported overload or an exported name that got a number is an error (the output is the same otherwise). [bindTransitive] is the command-line flag; when null `bind.transitive` is `GOKT_BIND_TRANSITIVE`, else `gokt.yaml`, else on (P-03).
     */
    fun build(
        cwd: Path, err: PrintStream = System.err, bindDir: Path? = null, debug: Boolean = false,
        noCache: Boolean = false, bindTransitive: Boolean? = null,
        env: Map<String, String> = System.getenv(), tests: Boolean = false, exportCheck: Boolean = false,
        goVersion: (() -> String)? = null, tags: List<String>? = null, toolchain: String? = null,
    ): BuildOutcome {
        val layout = try { ProjectLayout.load(cwd, tests, env) } catch (e: ProjectException) { err.println("gokt: ${e.message}"); return BuildOutcome(1, null) }
        ProjectLayout.announceRoot(layout.root, cwd, env, err)
        (if (goVersion != null) GoVersionCheck.probe(env, goVersion) else GoVersionCheck.probe(env))?.let { err.println("gokt: $it"); return BuildOutcome(1, layout) }
        goWorkHint(layout.root, env)?.let { err.println("gokt: $it") }
        val work = layout.root.resolve("build/gokt")
        val gen = layout.root.resolve("gen")
        val transitive = resolveBindTransitive(bindTransitive, layout.config) { env[it] }
        val goTags = try { resolveTags(tags, layout.config) { env[it] } } catch (e: ProjectException) { err.println("gokt: ${e.message}"); return BuildOutcome(1, layout) }
        val before = try { BuildDigest.compute(layout, debug, transitive, toolchain = toolchain ?: BuildDigest.toolchainFingerprint(), env = env, tests = tests, exportCheck = exportCheck, tags = goTags) } catch (e: java.io.IOException) { null }
        if (!noCache && before != null && BuildDigest.upToDate(work, before, gen)) {
            err.println("gokt: gen/ is up to date (no input changed since the last build; --no-cache builds anyway)")
            return BuildOutcome(0, layout, skipped = true)
        }
        BuildDigest.forget(work)
        val bindings = bindingsOf(layout, err, bindDir, transitive, env, goTags)
        // P-238 (GK-059): go.mod and go.sum hold the libraries' modules before a Go name is resolved (testsBindMore resolves the names of the tests) or a package is bound
        if (!prepareGoMod(layout, err, env)) return BuildOutcome(1, layout)
        val code = compile(layout, bindings, err, env, gen, layout.root.resolve(gokotlin.driver.Embeds.DIR), if (debug) LinePaths.ABSOLUTE else LinePaths.RELATIVE, exportCheck)
        if (code != 0) return BuildOutcome(code, layout)
        // P-179 (GK-041): the indirect requirements and the checksums of the libraries' Go modules, so that a plain `go build` of gen/ works; a failure is a warning and keeps the next build from being skipped
        if (layout.libraries.isNotEmpty()) {
            val goMod = layout.root.resolve("go.mod")
            val was = runCatching { java.nio.file.Files.readString(goMod) }.getOrNull()
            val problem = Dependencies.completeGoMod(layout.root, env, tests, goTags)
            if (problem != null) { err.println("gokt: warning: $problem"); return BuildOutcome(0, layout) }
            if (was != null && runCatching { java.nio.file.Files.readString(goMod) }.getOrNull() != was) err.println("gokt: go.mod now lists the indirect requirements of the dependencies' Go modules (go.sum completed too)")
        }
        // go list may have completed go.mod and go.sum (-mod=mod): record the inputs as they are now, unless the sources moved during the build
        runCatching {
            val after = BuildDigest.compute(layout, debug, transitive, toolchain = toolchain ?: BuildDigest.toolchainFingerprint(), env = env, tests = tests, exportCheck = exportCheck, tags = goTags)
            if (before != null && after.parts["sources"] == before.parts["sources"]) BuildDigest.store(work, after, gen)
        }
        return BuildOutcome(0, layout)
    }

    /**
     * The compile of a resolved [layout] into [gen] (the part of a build after the project resolution and the `go.mod` preparation; P-252a shares it between [build] and
     * [CompileMain]): the stubs of the sources (P-173: of the tests too when they bind more, for the IDE), [Driver.compile], the diagnostics on [err], then `gen/` pruned to the
     * files of this compile, or removed when the compile failed. [resources] is the directory the `@GoEmbed` patterns of the project resolve against. [writeSourceRoots]: write
     * `build/gokt/dependencies.txt` (the native `gokt` writes it itself before a compile request). Returns 0, 1 (project or compile errors) or 2 (an internal error).
     */
    internal fun compile(
        layout: ProjectLayout, bindings: GoBindings?, err: PrintStream, env: Map<String, String>, gen: Path, resources: Path, linePaths: LinePaths, exportCheck: Boolean,
        writeSourceRoots: Boolean = true, givenStubs: List<Path>? = null,
    ): Int {
        val work = layout.root.resolve("build/gokt")
        // P-253: the native gokt bound the packages of a compile request and wrote the stubs (and the IDE's set after the compile); [bindings] is null then
        val stubs = givenStubs ?: run {
            checkNotNull(bindings) { "a compile without stubs needs the bindings" }
            // P-173 / P-188: the compile sees the stubs of the sources alone; when the tests bind more, those go to a directory of their own and the IDE's (sources and tests) is written once, below
            val compileStubs = if (testsBindMore(layout, bindings)) work.resolve(COMPILE_STUBS) else null.also { work.resolve(COMPILE_STUBS).toFile().deleteRecursively() }
            stubsOf(layout, err, bindings, compileStubs, writeSourceRoots) ?: return 1
        }
        // P-188: gen/ is not deleted first; the compile writes only the files whose bytes changed and the rest is removed below (gen/ is a source root of the IDE, a rewritten file is indexed again)
        val result = Driver.compile(layout.sources, layout.outDir, layout.root, stubs = stubs, packageName = layout.goPackage, packages = layout::target, linePaths = linePaths, env = env, testSources = layout.testSources.toSet(), exportCheck = exportCheck, marksDir = gen, resources = resources, libraryFiles = layout.libraryOf, libraryResources = layout.libraryResources)
        // P-173: the compile above saw the stubs of the sources only; the IDE directory gets the ones of the tests back
        if (bindings != null) testStubsAfterBuild(layout, bindings, err, env)
        result.diagnostics.forEach(err::println)
        result.internalError?.let(err::println)
        if (!result.ok) {
            gen.toFile().deleteRecursively()
            return if (result.exitCode == 1) 1 else 2
        }
        gokotlin.driver.OutputFiles.prune(gen, result.outputs, removeEmptyRoot = true)
        return 0
    }

    /**
     * The Go binding stubs that the sources of [layout] need (cached below `build/gokt`), with the binder [bindings]; null (the problem is on [err]) when a Go package cannot be
     * bound. [goModReady]: the caller ran [prepareGoMod] already, before it resolved any `go.*` name with [bindings]. [writeSourceRoots]: write `build/gokt/dependencies.txt`
     * too (a compile request has it written by the native `gokt`, P-252a/b). [into]: the stubs directory, null for the IDE's.
     */
    internal fun stubsFor(layout: ProjectLayout, err: PrintStream, bindings: GoBindings, env: Map<String, String>, into: Path?, goModReady: Boolean, writeSourceRoots: Boolean): List<Path>? {
        if (!goModReady && !prepareGoMod(layout, err, env)) return null
        return stubsOf(layout, err, bindings, into, writeSourceRoots)
    }

    /** [stubsFor] after the `go.mod` preparation; [writeSourceRoots]: write `build/gokt/dependencies.txt` too (a compile request has it written by the native `gokt`). */
    private fun stubsOf(layout: ProjectLayout, err: PrintStream, bindings: GoBindings, into: Path?, writeSourceRoots: Boolean): List<Path>? =
        try {
            if (writeSourceRoots) Dependencies.writeSourceRoots(layout)
            val blank = bindings.blankImportProblems(layout.sources, layout.root)
            if (blank.isNotEmpty()) { blank.forEach(err::println); null } else bindings.stubsFor("", bindings.request(layout.sources), into)
        } catch (e: ProjectException) {
            err.println("gokt: ${e.message}"); null
        } catch (e: Exception) {
            err.println("gokt: cannot bind the Go packages: ${e.message}"); null
        }

    /**
     * The Go modules that the libraries import must be in `go.mod`, with their checksums in `go.sum`, before their packages are named or bound (P-145, ADR-0045 #5; P-238): the
     * libraries' requirements ([Dependencies.syncGoMod]), then the checksums ([Dependencies.completeSums]). Nothing runs for a project without libraries, and no go command when both
     * files are complete. False when they cannot be completed: one line on [err] (`gokt: go.mod and go.sum are incomplete for the dependencies: ...`), no binder or Kotlin errors after it.
     */
    internal fun prepareGoMod(layout: ProjectLayout, err: PrintStream, env: Map<String, String>): Boolean {
        if (layout.libraries.isEmpty()) return true
        return try {
            val sync = Dependencies.syncGoMod(layout.root, layout.libraries, env)
            val goSum = layout.root.resolve("go.sum")
            val before = runCatching { java.nio.file.Files.readString(goSum) }.getOrNull()
            val downloaded = Dependencies.completeSums(layout.root, layout.libraries, env, force = sync.changed)
            // said after the download, so that a failure is the one line of its exception
            if (sync.changed) err.println("gokt: go.mod now requires " + goModChange(sync))
            else if (downloaded && runCatching { java.nio.file.Files.readString(goSum) }.getOrNull() != before) err.println("gokt: go.sum now lists the checksums of the dependencies' Go modules")
            true
        } catch (e: ProjectException) {
            err.println("gokt: ${e.message}"); false
        } catch (e: java.io.IOException) {
            err.println("gokt: cannot complete go.mod for the dependencies: ${e.message}"); false
        }
    }

    /** `a@v1, b@v2 (needed by the dependencies) and 3 modules that they require indirectly`; `3 modules that the dependencies require indirectly` without direct ones. */
    internal fun goModChange(sync: Dependencies.GoModSync): String {
        val n = sync.indirect.size
        val modules = if (n == 1) "1 module" else "$n modules"
        if (sync.direct.isEmpty()) return "$modules that the dependencies require indirectly"
        return sync.direct.joinToString(", ") + " (needed by the dependencies)" + if (n == 0) "" else " and $modules that they require indirectly"
    }

    /** Where `gokt build` writes the stubs it compiles with when they are not the IDE's set ([testsBindMore]): below `build/gokt`, not a source root of the IDE. */
    internal const val COMPILE_STUBS = "compile-stubs"

    /** True when the Kotlin tests that this build does not compile import Go packages or extensions that the sources do not (P-173); false when that cannot be told (the build then works as before). */
    private fun testsBindMore(layout: ProjectLayout, bindings: GoBindings): Boolean {
        val tests = layout.uncompiledTestFiles
        if (tests.isEmpty()) return false
        return try {
            runCatching { bindings.resolveNames(layout.sources + tests) } // P-229: one go list for the names of both; a problem shows in the requests
            val sources = bindings.request(layout.sources)
            sources + bindings.request(tests) != sources
        } catch (e: Exception) { false }
    }

    /** The binder of [layout]; [cache] is the binding cache ([bindCacheDir], or the one a compile request names). */
    internal fun bindingsOf(layout: ProjectLayout, err: PrintStream, bindDir: Path?, transitive: Boolean, env: Map<String, String>, tags: List<String>, cache: Path = bindCacheDir(layout.root)): GoBindings {
        if (verboseEnabled(env) && cache != layout.root.resolve("build/gokt/cache")) err.println("gokt: binding cache $cache (shared by the projects of ${cache.parent.parent.parent.resolve("go.work")})")
        return GoBindings(bindDir ?: defaultBindDir(env), layout.root.resolve("build/gokt"), layout.root, transitive, { err.println("gokt: $it") }, layout.config.bindExtra, env, tags, layout.bindNonNull, cache)
    }

    /**
     * Where the binding cache of the project in [root] lives (P-183, GK-042): `build/gokt/cache` below the directory of the nearest `go.work` (at [root] or above it) that
     * lists [root] in a `use` directive, so the projects of one workspace (P-169: `gokt add` writes the `use` lines) bind a Go package once; else the project's own
     * `build/gokt/cache`. Only the location: gokt builds with `GOWORK=off` all the same. The keys of the entries do not depend on the project ([GoBindings.closureKeys]).
     */
    fun bindCacheDir(root: Path): Path {
        val project = root.toAbsolutePath().normalize()
        val own = project.resolve("build/gokt/cache")
        var dir: Path? = project
        while (dir != null) {
            val work = dir.resolve("go.work")
            if (java.nio.file.Files.isRegularFile(work)) {
                val listed = runCatching { goWorkUses(java.nio.file.Files.readString(work)) }.getOrDefault(emptyList()).any { same(dir!!.resolve(it).normalize(), project) }
                return if (listed) dir.resolve("build/gokt/cache") else own
            }
            dir = dir.parent
        }
        return own
    }

    /**
     * P-239 (GK-093): the warning for a `go.work` that the Go tools use in the project [root] and that does not `use` it, or null. The file is the one Go takes: `GOWORK` of [env]
     * (`off` is none, an absolute path is that file), else the nearest `go.work` at [root] or above it. Without the `use` line `go build`, `go vet` and gopls in the project
     * stop with `main module (...) does not contain package ...`; gokt itself builds with `GOWORK=off` and does not need it. The file is not changed.
     */
    internal fun goWorkHint(root: Path, env: Map<String, String>): String? {
        val project = root.toAbsolutePath().normalize()
        val work = goWorkOf(project, env["GOWORK"]) ?: return null
        val text = runCatching { java.nio.file.Files.readString(work) }.getOrNull() ?: return null
        val dir = work.toAbsolutePath().normalize().parent ?: return null
        if (goWorkUses(text).any { same(dir.resolve(it).normalize(), project) }) return null
        val rel = dir.relativize(project).toString().replace('\\', '/')
        val use = when {
            rel.isEmpty() -> "."
            rel == ".." || rel.startsWith("../") -> rel
            else -> "./$rel"
        }
        return "warning: $work does not use this project, so go build, go vet and gopls in $project stop with \"main module ... does not contain package\"; " +
            "add the line `use $use` to it (gokt builds with GOWORK=off and does not need it)"
    }

    /** The `go.work` that Go uses in [project] for the value [gowork] of `GOWORK`, or null (`off`, a relative path, which Go refuses, or no file). */
    private fun goWorkOf(project: Path, gowork: String?): Path? {
        if (gowork == "off") return null
        if (!gowork.isNullOrEmpty() && gowork != "auto") return Path.of(gowork).takeIf { it.isAbsolute && java.nio.file.Files.isRegularFile(it) }
        var dir: Path? = project
        while (dir != null) {
            val work = dir.resolve("go.work")
            if (java.nio.file.Files.isRegularFile(work)) return work
            dir = dir.parent
        }
        return null
    }

    /** The directories of the `use` directives of a `go.work` (single lines and blocks, quotes removed), as written. */
    internal fun goWorkUses(text: String): List<String> {
        val out = ArrayList<String>()
        var block = false
        for (raw in text.lines()) {
            val line = raw.substringBefore("//").trim()
            if (line.isEmpty()) continue
            when {
                block && line == ")" -> block = false
                block -> out += line.trim('"', '`')
                line == "use (" || line == "use(" -> block = true
                line.startsWith("use ") || line.startsWith("use\t") -> out += line.removePrefix("use").trim().trim('"', '`')
            }
        }
        return out
    }

    private fun same(a: Path, b: Path): Boolean = a == b || runCatching { java.nio.file.Files.isSameFile(a, b) }.getOrDefault(false)

    /**
     * P-173: after a build without the tests, `build/gokt/bindings` gets the stubs of the sources and the tests (`src/test/kotlin`), the set that `gokt stubs` writes, so that a build does not
     * take away the IDE's stub of a Go package that only a test imports. The build itself compiled with the stubs of its sources; when the tests need nothing more, nothing is written.
     * Best effort: a package of the tests that cannot be bound leaves the stubs of the sources (said with `GOKT_VERBOSE=1`); `gokt test` and `gokt stubs` report it.
     */
    internal fun testStubsAfterBuild(layout: ProjectLayout, bindings: GoBindings, err: PrintStream, env: Map<String, String>) {
        val tests = layout.uncompiledTestFiles
        if (tests.isEmpty()) return
        try {
            val sources = bindings.request(layout.sources)
            val all = sources + bindings.request(tests)
            if (all != sources) bindings.stubsFor("", all)
        } catch (e: Exception) {
            if (verboseEnabled(env)) err.println("gokt: the stubs of the tests were not written: ${e.message}")
        }
    }

    /**
     * `gokt stubs` (S8-03): writes the Go binding stubs of the project that contains [cwd] without compiling, so that an IDE sees the `go.*` packages. Returns the directory that holds
     * `go/` (a source root), `build/gokt/bindings` of the project, or null on failure. P-173: the stubs cover the `go.*` imports of the tests (`src/test/kotlin`) too, which the IDE analyses
     * with the sources (P-45); a build without tests still compiles with the stubs of its sources alone. When only the packages of the tests cannot be bound, the stubs of the sources are
     * written and the problem is a warning (the IDE keeps the rest; `gokt test` fails on it).
     */
    fun stubs(cwd: Path, err: PrintStream = System.err, bindDir: Path? = null, bindTransitive: Boolean? = null, env: Map<String, String> = System.getenv(), tags: List<String>? = null): Path? {
        val layout = try { ProjectLayout.load(cwd, env = env) } catch (e: ProjectException) { err.println("gokt: ${e.message}"); return null }
        ProjectLayout.announceRoot(layout.root, cwd, env, err)
        val goTags = try { resolveTags(tags, layout.config) { env[it] } } catch (e: ProjectException) { err.println("gokt: ${e.message}"); return null }
        val bindings = bindingsOf(layout, err, bindDir, resolveBindTransitive(bindTransitive, layout.config) { env[it] }, env, goTags)
        if (!prepareGoMod(layout, err, env)) return null
        return try {
            Dependencies.writeSourceRoots(layout)
            val tests = layout.uncompiledTestFiles
            if (tests.isNotEmpty()) runCatching { bindings.resolveNames(layout.sources + tests) } // P-229: one go list for the names of both; a problem shows below
            val sources = bindings.request(layout.sources)
            if (tests.isEmpty()) bindings.stubsFor("", sources) else {
                try {
                    bindings.stubsFor("", sources + bindings.request(tests))
                } catch (e: Exception) {
                    bindings.stubsFor("", sources) // a problem of the sources themselves fails the command
                    err.println("gokt: warning: the stubs cover the sources only, the Go packages that the tests import cannot be bound: ${e.message}")
                }
            }
            layout.root.resolve("build/gokt/bindings").also { java.nio.file.Files.createDirectories(it) }
        } catch (e: ProjectException) {
            err.println("gokt: ${e.message}"); null
        } catch (e: Exception) {
            err.println("gokt: cannot bind the Go packages: ${e.message}"); null
        }
    }

    /** The stubs of loose sources (the repository's golden cases, which have no go.mod): the offline standard-library module below [work]. */
    fun stubs(sourceDirs: List<Path>, work: Path, err: PrintStream = System.err, bindDir: Path? = null, bindTransitive: Boolean? = null, env: Map<String, String> = System.getenv()): Path? {
        val sources = sourceDirs.flatMap { d -> java.nio.file.Files.walk(d).use { s -> s.filter { it.toString().endsWith(".kt") && java.nio.file.Files.isRegularFile(it) }.sorted().toList() } }
        return stubsOf(sources, work, null, err, bindDir ?: defaultBindDir(env), resolveBindTransitive(bindTransitive, ProjectConfig()) { env[it] }, emptyList(), env)
    }

    private fun stubsOf(sources: List<Path>, work: Path, moduleDir: Path?, err: PrintStream, bindDir: Path, bindTransitive: Boolean, extra: List<String>, env: Map<String, String>): Path? = try {
        GoBindings(bindDir, work, moduleDir, bindTransitive, { err.println("gokt: $it") }, extra, env).stubsFor("", sources)
        work.resolve("bindings").also { java.nio.file.Files.createDirectories(it) }
    } catch (e: ProjectException) {
        err.println("gokt: ${e.message}"); null
    } catch (e: Exception) {
        err.println("gokt: cannot bind the Go packages: ${e.message}"); null
    }

    /**
     * `go mod download` before `go run` / `go test` (P-89): it fetches the modules of the project without the `go: downloading ...` lines that `go run` prints on the first build.
     * Its output is shown only when it fails or `GOKT_VERBOSE=1`; a failure is not final here, the command that follows reports it again.
     */
    private fun fetchModules(layout: ProjectLayout, err: PrintStream, env: Map<String, String> = System.getenv()) {
        try {
            val pb = ProcessBuilder("go", "mod", "download").directory(layout.root.toFile()).redirectErrorStream(true)
            pb.environment().putIfAbsent("GOWORK", "off")
            pb.environment().putIfAbsent("GOFLAGS", "-mod=mod")
            val p = pb.start()
            val text = p.inputStream.readBytes().toString(Charsets.UTF_8).trimEnd()
            if ((p.waitFor() != 0 || verboseEnabled(env)) && text.isNotEmpty()) err.println(text)
        } catch (e: java.io.IOException) { /* the command that follows reports a missing go */ }
    }

    /**
     * `gokt run args`: the program is built with `go build` (the tags of the project) to `build/gokt/run/<main>` and started with stdio inherited (its stdout goes to
     * [stdout] when given); returns the exit code of the program. P-167 (GK-032): the program is started directly, not by `go run`, which prints `exit status N` and
     * exits 1, so `gokt run` exits with the status of the program. 1 is a build that failed (gokt's own failure, before the program starts), 127 is `go` that cannot be started.
     */
    fun run(layout: ProjectLayout, args: List<String>, err: PrintStream = System.err, stdout: java.io.OutputStream? = null, tags: List<String>? = null, env: Map<String, String> = System.getenv()): Int {
        if (!layout.isProgram) { err.println("gokt: nothing to run: no file declares fun main"); return 1 }
        fetchModules(layout, err)
        val goTags = try { resolveTags(tags, layout.config) { env[it] } } catch (e: ProjectException) { err.println("gokt: ${e.message}"); return 1 }
        val binary = layout.root.resolve("build/gokt/run").resolve(layout.goTarget.substringAfterLast('/')).toAbsolutePath()
        java.nio.file.Files.createDirectories(binary.parent)
        val build = ProcessBuilder(listOf("go", "build", "-o", binary.toString()) + tagArgs(goTags) + listOf(layout.goTarget)).directory(layout.root.toFile())
            .redirectInput(ProcessBuilder.Redirect.INHERIT).redirectOutput(ProcessBuilder.Redirect.INHERIT).redirectError(ProcessBuilder.Redirect.INHERIT)
        build.environment().putIfAbsent("GOWORK", "off")
        build.environment().putIfAbsent("GOFLAGS", "-mod=mod")
        try {
            if (build.start().waitFor() != 0) return 1
        } catch (e: java.io.IOException) { err.println("gokt: cannot run go: ${e.message}. Is Go installed and on PATH?"); return 127 }
        val pb = ProcessBuilder(listOf(binary.toString()) + args).directory(layout.root.toFile()).redirectInput(ProcessBuilder.Redirect.INHERIT).redirectError(ProcessBuilder.Redirect.INHERIT)
        if (stdout == null) pb.redirectOutput(ProcessBuilder.Redirect.INHERIT)
        return try {
            val p = pb.start()
            if (stdout != null) p.inputStream.copyTo(stdout)
            p.waitFor()
        } catch (e: java.io.IOException) { err.println("gokt: cannot start $binary: ${e.message}"); 127 }
    }

    /**
     * `go test ./...` in the project, stdio inherited (the output goes to [stdout] when given): [goArgs] are the arguments after `--` (`-run`, `-race`, `-v`, ...), `GOWORK=off`. A package
     * pattern among them (`./gen/a/`) replaces `./...` (P-239, [GoTestArgs]). Returns the exit code of `go test` (P-45); `go` that cannot be started is 127. The Kotlin tests must have been
     * compiled before ([build] with `tests`).
     */
    fun test(layout: ProjectLayout, goArgs: List<String>, err: PrintStream = System.err, stdout: java.io.OutputStream? = null, tags: List<String>? = null, env: Map<String, String> = System.getenv()): Int {
        fetchModules(layout, err)
        val goTags = try { resolveTags(tags, layout.config) { env[it] } } catch (e: ProjectException) { err.println("gokt: ${e.message}"); return 1 }
        val pb = ProcessBuilder(goTestCommand(goTags, goArgs)).directory(layout.root.toFile()).redirectInput(ProcessBuilder.Redirect.INHERIT).redirectError(ProcessBuilder.Redirect.INHERIT)
        if (stdout == null) pb.redirectOutput(ProcessBuilder.Redirect.INHERIT)
        pb.environment()["GOWORK"] = "off"
        pb.environment().putIfAbsent("GOFLAGS", "-mod=mod")
        return try {
            val p = pb.start()
            if (stdout != null) p.inputStream.copyTo(stdout)
            p.waitFor()
        } catch (e: java.io.IOException) { err.println("gokt: cannot run go: ${e.message}. Is Go installed and on PATH?"); 127 }
    }

    /** The command line of `gokt test` (P-239): `go test`, the `-tags` of the build, then [goArgs] with `./...` in front when they name no package ([GoTestArgs.command]). */
    internal fun goTestCommand(goTags: List<String>, goArgs: List<String>): List<String> = listOf("go", "test") + tagArgs(goTags) + GoTestArgs.command(goArgs)

    /**
     * `bind.transitive`, first that is set of: the command-line flag [flag], `GOKT_BIND_TRANSITIVE` (`0` or `1`), `bind.transitive` of `gokt.yaml`, on (P-03, P-19, Q220).
     * The Gradle plugin reads the same file and passes the variable through, so a build is the same from the shell and from Gradle.
     */
    fun resolveBindTransitive(flag: Boolean?, config: ProjectConfig, env: (String) -> String? = System::getenv): Boolean =
        flag ?: when (env("GOKT_BIND_TRANSITIVE")) { "0" -> false; "1" -> true; else -> null } ?: config.bindTransitive ?: true

    /**
     * The Go build tags (P-128), first that is set of: the command-line flag [flag] (`--tags a,b`), `GOKT_TAGS` (comma separated), `build.tags` of `gokt.yaml`, none. Sorted and distinct.
     * They go to the binder (`go list -tags`, part of the bind cache key), into the build digest and to `go run` / `go test`; `gen/` itself does not depend on them (ADR-0042).
     */
    fun resolveTags(flag: List<String>?, config: ProjectConfig, env: (String) -> String? = System::getenv): List<String> =
        (flag ?: env("GOKT_TAGS")?.takeIf { it.isNotBlank() }?.let { parseTags(it, "GOKT_TAGS") } ?: config.buildTags).distinct().sorted()

    /** `a,b` -> `[a, b]`; a tag is letters, digits, `_` and `.`. [what] names the source in the message. */
    fun parseTags(text: String, what: String): List<String> = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }.onEach { t ->
        if (!t.all { it.isLetterOrDigit() || it == '_' || it == '.' }) throw ProjectException("$what needs Go build tags (letters, digits, _ and .) separated by commas, got '$t'")
    }

    /** `-tags=a,b` for `go run` / `go test` / `go build`, nothing without tags. */
    internal fun tagArgs(tags: List<String>): List<String> = if (tags.isEmpty()) emptyList() else listOf("-tags=" + tags.joinToString(","))

    fun defaultBindDir(env: Map<String, String> = System.getenv()): Path {
        val p = env["GOKT_BIND_DIR"] ?: System.getProperty("gokt.bindDir")
        // a prebuilt gokt-bind (GOKT_BIND, set by the Gradle plugin) needs no bind sources; the path is then never read
        ?: env["GOKT_BIND"]?.takeIf { it.isNotBlank() && java.io.File(it).isFile }?.let { return Path.of("") }
        ?: throw ProjectException("the bind module is unknown: set GOKT_BIND_DIR to the bind/ directory of the gokotlin checkout")
        return Path.of(p)
    }
}

fun main(args: Array<String>) {
    val (argv, env) = Cli.withVerbose(args.toList(), System.getenv())
    val commandEnv = BindSetup.environment(argv, env, System.err)
    val code = Cli.execute(argv, env = commandEnv)
    // P-250: a missing or refused start-up cache is created in the background for the next command
    AotCache.afterCommand(argv, commandEnv)
    exitProcess(code)
}
