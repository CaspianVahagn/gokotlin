import go.os.getenv
import go.path.filepath.clean
import go.os.removeAll
import go.path.filepath.join

/**
 * P-253: the bindings of a build through a compile request, in the native `gokt` (`Gokt.compile` of the JVM until then): the stubs the compile needs are written before the
 * request and named in it (`"stubs"`), so the JVM runs no `go list` and no `gokt-bind`; after the compile the IDE's set (sources and tests, P-173) is completed.
 */

/** The stub files a compile is given: the stubs of the Go packages, sorted, then the extension sources. */
class NativeStubs(val files: List<String>)

/** Where `gokt build` writes the stubs it compiles with when they are not the IDE's set (`Gokt.COMPILE_STUBS`, P-188). */
const val COMPILE_STUBS = "compile-stubs"

/**
 * The binder of [project] for a build with the toolchain of [version] on [classpath]: its binding cache ([bindCacheDir], said with `GOKT_VERBOSE=1` when it is a workspace's), the
 * binder of that version ([bindEnvironment]) and the extension sources of the toolchain. The stubs follow the stdlib of their compiler, so [version] must be this `gokt`'s;
 * another one is refused in one line, exit 2 ([otherVersionStubs]; P-260: the toolchain has no binder of its own; a build is refused here, after the no-op decision and before a JVM starts).
 * With [out] (P-682) everything it writes goes there: the work files, a binding cache of its own, the copies of `go.mod` and `go.sum`.
 */
fun projectBinder(
    s: Settings, version: String, classpath: String, project: ResolvedProject, transitive: Boolean, tags: List<String>, goVersion: String?, out: BindOut? = null,
): GoBinder {
    if (version != GOKT_VERSION) throw GoktException(otherVersionStubs(version), 2)
    if (out != null) {
        return GoBinder(
            project.root, out.dir, join(out.dir, "cache"), transitive, project.config.bindExtra, tags, project.bindNonNull, bindEnvironment(s, version), goVersion, extSourcesOf(classpath),
            { line -> eprintln(line) },
            ideStubsOf(project), out.module.goMod,
        )
    }
    val cache = bindCacheDir(project.root)
    if (verboseOutput() && cache != join(project.root, "build", "gokt", "cache")) {
        note("binding cache $cache (shared by the projects of ${join(parentOf(parentOf(parentOf(cache))), "go.work")})")
    }
    return GoBinder(
        project.root, project.work, cache, transitive, project.config.bindExtra, tags, project.bindNonNull, bindEnvironment(s, version), goVersion, extSourcesOf(classpath),
        { line -> eprintln(line) },
        ideStubsOf(project),
    )
}

/**
 * P-435: the policy of the stubs for the IDE of the required modules: on unless `bind.ide: false` in `gokt.yaml` or `GOKT_IDE_STUBS=0`; the modules of the gokotlin libraries
 * (`dependencies:`, followed ones included) are left out, their Kotlin API is the one to use.
 */
fun ideStubsOf(project: ResolvedProject): IdeStubs? {
    if (!project.config.bindIde || getenv("GOKT_IDE_STUBS") == "0") return null
    return IdeStubs(project.libraries.map { it.module }.distinct().sorted())
}

/** The files the compile reads, in the order of `ProjectLayout.sources`: the project's sources, its compiled tests, the libraries' sources. */
fun compiledSources(project: ResolvedProject): List<String> = project.mainSources + project.fixtureSources + project.testSources + project.libraries.flatMap { it.sources }

/** True when the tests that this build does not compile need Go packages or extensions that the sources do not (P-173); false when that cannot be told. */
private fun testsBindMore(binder: GoBinder, sources: List<String>, tests: List<String>): Boolean {
    if (tests.isEmpty()) return false
    return try {
        try {
            binder.resolveNames(sources + tests) // P-229: one go list for the names of both; a problem shows in the requests
        } catch (e: Exception) {
        }
        val own = binder.request(sources)
        !own.plus(binder.request(tests)).same(own)
    } catch (e: Exception) {
        false
    }
}

/**
 * The stubs of [project]'s compile (`Gokt.compile` and `stubsOf`): in `build/gokt/bindings` (the IDE's source root), or in `build/gokt/compile-stubs` when the uncompiled tests
 * bind more (the IDE's set is written after the compile, [ideStubsAfterCompile]). Null when they cannot be made: the `@GoBlankImport` problems or `gokt: <message>` are on stderr.
 */
fun compileStubs(binder: GoBinder, project: ResolvedProject): NativeStubs? {
    val sources = compiledSources(project)
    val compileDir = join(project.work, COMPILE_STUBS)
    val into = if (testsBindMore(binder, sources, project.uncompiledTests)) {
        compileDir
    } else {
        if (exists(compileDir)) removeAll(compileDir)
        join(project.work, "bindings")
    }
    try {
        val blank = binder.blankImportProblems(sources, project.root)
        if (blank.isNotEmpty()) {
            for (line in blank) eprintln(line)
            return null
        }
        val request = binder.request(sources)
        return NativeStubs(binder.stubsFor(request, into, testOnlyPackages(binder, request, project.uncompiledTests), into != compileDir))
    } catch (e: BinderUnknown) {
        note(e.message ?: "the bind module is unknown")
        return null
    } catch (e: Exception) {
        note("cannot bind the Go packages: ${e.message}")
        return null
    }
}

/**
 * P-266 (GK-098): the Go packages that only the tests which this build does not compile import, the sources' [request] being the others; empty when there are no such tests or
 * they cannot be resolved (their `bind.nonNull` warnings are then said as before).
 */
private fun testOnlyPackages(binder: GoBinder, request: BindRequest, tests: List<String>): List<String> {
    if (tests.isEmpty()) return emptyList()
    return try {
        binder.request(tests).packages.filter { it !in request.packages }
    } catch (e: Exception) {
        emptyList()
    }
}

/**
 * P-173 (`Gokt.testStubsAfterBuild`): after a compile without the tests, `build/gokt/bindings` gets the stubs of the sources and the tests, when the tests need more. Best effort:
 * a package of the tests that cannot be bound leaves the stubs as they are (said with `GOKT_VERBOSE=1`).
 */
fun ideStubsAfterCompile(binder: GoBinder, project: ResolvedProject) {
    val tests = project.uncompiledTests
    if (tests.isEmpty()) return
    try {
        val sources = binder.request(compiledSources(project))
        val all = sources.plus(binder.request(tests))
        if (!all.same(sources)) binder.stubsFor(all, join(project.work, "bindings"), emptyList(), true)
    } catch (e: Exception) {
        if (verboseOutput()) note("the stubs of the tests were not written: ${e.message}")
    }
}

/** The binder's failure as `Gokt.stubs` says it: `gokt: <message>` for an unknown binder, `gokt: cannot bind the Go packages: <message>` else. */
private fun bindFailure(e: Exception): Int {
    if (e is BinderUnknown || e is GoktException) note(e.message ?: "the bind module is unknown") else note("cannot bind the Go packages: ${e.message}")
    return 1
}

/**
 * `gokt bind` / `gokt stubs` (P-252c; `Gokt.stubs` of the JVM until then): the Go binding stubs of the project in `build/gokt/bindings` without compiling, the IDE's set: the
 * sources' and the tests' (P-173), or the sources' alone with a warning when only the packages of the tests cannot be bound. The directory goes to stdout. With
 * `--out <dir>` (P-682) they go to `<dir>/bindings`, with the stdlib sources and the lists of source directories next to them, and nothing is written into the project
 * ([BindOut]). With `--sources <dir>... --work <dir>` the stubs of loose sources ([bindLooseSources], the repository's golden cases). [version] and [classpath] are the toolchain's: the stubs are
 * this `gokt`'s, so they must be of its version.
 */
fun bindCommand(s: Settings, version: String, classpath: String, p: ParsedCommand, cwd: String): Int {
    val transitiveFlag = transitiveFlagOf(p)
    val tagFlag = tagFlagOf(p)
    val sourceDirs = p.all("--sources")
    val outFlag = p.flags["--out"]
    if (sourceDirs.isNotEmpty()) {
        if (outFlag != null) throw UsageProblem("gokt bind --out is for a project; the stubs of --sources go to --work <dir>")
        val work = p.flags["--work"] ?: throw UsageProblem("gokt bind --sources needs --work <dir>")
        return bindLooseSources(s, version, classpath, sourceDirs.map { resolveAgainst(cwd, it) }, resolveAgainst(cwd, work), resolveTransitive(transitiveFlag, GoktYaml()) { k -> getenv(k) })
    }
    val out = if (outFlag == null) null else openBindOut(findBuildRoot(cwd), resolveAgainst(cwd, outFlag))
    val modFile = out?.module?.goMod
    if (out != null) out.module.open()
    val project = resolveProject(cwd, false) { m, v, by -> goModDownloadDir(findBuildRoot(cwd), m, v, by, modFile) }
    if (out != null) out.module.settle(project.libraries)
    if (project.root != clean(cwd) || verboseOutput()) note("project ${project.root}")
    val tags = buildTags(tagFlag, project.config)
    val transitive = resolveTransitive(transitiveFlag, project.config) { k -> getenv(k) }
    val binder = projectBinder(s, version, classpath, project, transitive, tags, goToolchainVersion(), out)
    if (!prepareGoMod(project, modFile)) return 1
    try {
        writeSourceRoots(project, out?.dir)
        val into = join(out?.dir ?: project.work, "bindings")
        val sources = compiledSources(project)
        val tests = project.uncompiledTests
        if (tests.isNotEmpty()) {
            try {
                binder.resolveNames(sources + tests) // P-229: one go list for the names of both; a problem shows below
            } catch (e: Exception) {
            }
        }
        val own = binder.request(sources)
        if (tests.isEmpty()) {
            binder.stubsFor(own, into, emptyList(), true)
        } else {
            try {
                binder.stubsFor(own.plus(binder.request(tests)), into, emptyList(), true)
            } catch (e: Exception) {
                binder.stubsFor(own, into, emptyList(), true) // a problem of the sources themselves fails the command
                note("warning: the stubs cover the sources only, the Go packages that the tests import cannot be bound: ${e.message}")
            }
        }
        ensureDir(into)
        if (out != null) {
            writeStdlib(classpath, join(out.dir, "stdlib"))
            writeIfChanged(join(out.dir, "sources.txt"), sourcesText(project))
            val lacking = out.module.lacking()
            if (lacking != null) note(lacking)
        }
        println(into)
        return 0
    } catch (e: Exception) {
        return bindFailure(e)
    }
}

/** The line for a toolchain of [version] whose stubs this `gokt` cannot write (they follow that compiler's stdlib and its `gokt-bind`). */
fun otherVersionStubs(version: String): String =
    "this gokt ($GOKT_GO_VERSION) writes the stubs of gokotlin $GOKT_GO_VERSION, the compiler is gokotlin ${goVersionOf(version)}: use gokt ${goVersionOf(version)} (go install github.com/CaspianVahagn/gokotlin/gokt@${goVersionOf(version)})"

/** The scratch Go module of loose sources (`GoBindings` without a module): an empty module, so that the standard library resolves offline. */
const val LOOSE_MODULE = "module goldencase\n\ngo 1.26\n"

/**
 * `gokt bind --sources <dir>... --work <dir>`: the stubs of the Kotlin files below [dirs] (each sorted, in the order given) in `<work>/bindings`, bound in the scratch module
 * `<work>/module` ([LOOSE_MODULE], rewritten when it differs) with the cache `<work>/cache`. Loose sources have no `gokt.yaml`: no `bind.extra`, `bind.nonNull` or tags.
 */
fun bindLooseSources(s: Settings, version: String, classpath: String, dirs: List<String>, work: String, transitive: Boolean): Int {
    if (version != GOKT_VERSION) throw GoktException(otherVersionStubs(version))
    for (d in dirs) if (!isDirectory(d)) throw GoktException("--sources $d is not a directory")
    val sources = dirs.flatMap { kotlinFiles(it) }
    val module = join(work, "module")
    ensureDir(module)
    val goMod = join(module, "go.mod")
    if (!isRegularFile(goMod) || readText(goMod) != LOOSE_MODULE) writeText(goMod, LOOSE_MODULE)
    val binder = GoBinder(
        module, work, join(work, "cache"), transitive, emptyList(), emptyList(), emptyList(), bindEnvironment(s, version), goToolchainVersion(), extSourcesOf(classpath),
        { line -> eprintln(line) },
    )
    try {
        val into = join(work, "bindings")
        binder.stubsFor(binder.request(sources), into)
        ensureDir(into)
        println(into)
        return 0
    } catch (e: Exception) {
        return bindFailure(e)
    }
}
