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
        val stubs = bindStubs(layout, err, bindDir, transitive, env, goTags) ?: return BuildOutcome(1, layout)
        layout.root.resolve("gen").toFile().deleteRecursively()
        val result = Driver.compile(layout.sources, layout.outDir, layout.root, stubs = stubs, packageName = layout.goPackage, packages = layout::target, linePaths = if (debug) LinePaths.ABSOLUTE else LinePaths.RELATIVE, env = env, testSources = layout.testSources.toSet(), exportCheck = exportCheck, marksDir = gen, resources = layout.root.resolve(gokotlin.driver.Embeds.DIR), libraryFiles = layout.libraryOf, libraryResources = layout.libraryResources)
        result.diagnostics.forEach(err::println)
        result.internalError?.let(err::println)
        if (!result.ok) {
            layout.root.resolve("gen").toFile().deleteRecursively()
            return BuildOutcome(if (result.exitCode == 1) 1 else 2, layout)
        }
        // go list may have completed go.mod and go.sum (-mod=mod): record the inputs as they are now, unless the sources moved during the build
        runCatching {
            val after = BuildDigest.compute(layout, debug, transitive, toolchain = toolchain ?: BuildDigest.toolchainFingerprint(), env = env, tests = tests, exportCheck = exportCheck, tags = goTags)
            if (before != null && after.parts["sources"] == before.parts["sources"]) BuildDigest.store(work, after, gen)
        }
        return BuildOutcome(0, layout)
    }

    /** The Go binding stubs that the sources of [layout] need (cached below `build/gokt`); null (the problem is on [err]) when a Go package cannot be bound. */
    internal fun bindStubs(layout: ProjectLayout, err: PrintStream, bindDir: Path?, transitive: Boolean, env: Map<String, String>, tags: List<String> = emptyList()): List<Path>? {
        val bindings = GoBindings(bindDir ?: defaultBindDir(env), layout.root.resolve("build/gokt"), layout.root, transitive, { err.println("gokt: $it") }, layout.config.bindExtra, env, tags, layout.bindNonNull)
        return try {
            // the Go modules that the libraries import must be in go.mod before their packages are bound (P-145, ADR-0045 #5)
            Dependencies.syncGoMod(layout.root, layout.libraries, env).takeIf { it.isNotEmpty() }?.let { err.println("gokt: go.mod now requires ${it.joinToString(", ")} (needed by the dependencies)") }
            Dependencies.writeSourceRoots(layout)
            val blank = bindings.blankImportProblems(layout.sources, layout.root)
            if (blank.isNotEmpty()) { blank.forEach(err::println); return null }
            bindings.stubsFor("", layout.sources)
        } catch (e: ProjectException) {
            err.println("gokt: ${e.message}"); null
        } catch (e: Exception) {
            err.println("gokt: cannot bind the Go packages: ${e.message}"); null
        }
    }

    /**
     * `gokt stubs` (S8-03): writes the Go binding stubs of the project that contains [cwd] (the same files `build` hands to the frontend) without compiling,
     * so that an IDE sees the `go.*` packages. Returns the directory that holds `go/` (a source root), `build/gokt/bindings` of the project, or null on failure.
     */
    fun stubs(cwd: Path, err: PrintStream = System.err, bindDir: Path? = null, bindTransitive: Boolean? = null, env: Map<String, String> = System.getenv(), tags: List<String>? = null): Path? {
        val layout = try { ProjectLayout.load(cwd, env = env) } catch (e: ProjectException) { err.println("gokt: ${e.message}"); return null }
        ProjectLayout.announceRoot(layout.root, cwd, env, err)
        val goTags = try { resolveTags(tags, layout.config) { env[it] } } catch (e: ProjectException) { err.println("gokt: ${e.message}"); return null }
        return stubsOf(layout.sources, layout.root.resolve("build/gokt"), layout.root, err, bindDir ?: defaultBindDir(env), resolveBindTransitive(bindTransitive, layout.config) { env[it] }, layout.config.bindExtra, env, goTags, layout.bindNonNull) {
            Dependencies.syncGoMod(layout.root, layout.libraries, env)
            Dependencies.writeSourceRoots(layout)
        }
    }

    /** The stubs of loose sources (the repository's golden cases, which have no go.mod): the offline standard-library module below [work]. */
    fun stubs(sourceDirs: List<Path>, work: Path, err: PrintStream = System.err, bindDir: Path? = null, bindTransitive: Boolean? = null, env: Map<String, String> = System.getenv()): Path? {
        val sources = sourceDirs.flatMap { d -> java.nio.file.Files.walk(d).use { s -> s.filter { it.toString().endsWith(".kt") && java.nio.file.Files.isRegularFile(it) }.sorted().toList() } }
        return stubsOf(sources, work, null, err, bindDir ?: defaultBindDir(env), resolveBindTransitive(bindTransitive, ProjectConfig()) { env[it] }, emptyList(), env)
    }

    private fun stubsOf(sources: List<Path>, work: Path, moduleDir: Path?, err: PrintStream, bindDir: Path, bindTransitive: Boolean, extra: List<String>, env: Map<String, String>, tags: List<String> = emptyList(), nonNull: List<String> = emptyList(), prepare: () -> Unit = {}): Path? = try {
        prepare()
        GoBindings(bindDir, work, moduleDir, bindTransitive, { err.println("gokt: $it") }, extra, env, tags, nonNull).stubsFor("", sources)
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
     * `go test ./...` in the project, stdio inherited (the output goes to [stdout] when given): [goArgs] are the flags after `--` (`-run`, `-race`, `-v`, ...), `GOWORK=off`. Returns the exit code of `go test`
     * (P-45); `go` that cannot be started is 127. The Kotlin tests must have been compiled before ([build] with `tests`).
     */
    fun test(layout: ProjectLayout, goArgs: List<String>, err: PrintStream = System.err, stdout: java.io.OutputStream? = null, tags: List<String>? = null, env: Map<String, String> = System.getenv()): Int {
        fetchModules(layout, err)
        val goTags = try { resolveTags(tags, layout.config) { env[it] } } catch (e: ProjectException) { err.println("gokt: ${e.message}"); return 1 }
        val pb = ProcessBuilder(listOf("go", "test") + tagArgs(goTags) + goArgs + listOf("./...")).directory(layout.root.toFile()).redirectInput(ProcessBuilder.Redirect.INHERIT).redirectError(ProcessBuilder.Redirect.INHERIT)
        if (stdout == null) pb.redirectOutput(ProcessBuilder.Redirect.INHERIT)
        pb.environment()["GOWORK"] = "off"
        pb.environment().putIfAbsent("GOFLAGS", "-mod=mod")
        return try {
            val p = pb.start()
            if (stdout != null) p.inputStream.copyTo(stdout)
            p.waitFor()
        } catch (e: java.io.IOException) { err.println("gokt: cannot run go: ${e.message}. Is Go installed and on PATH?"); 127 }
    }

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
    exitProcess(Cli.execute(argv, env = BindSetup.environment(argv, env, System.err)))
}
