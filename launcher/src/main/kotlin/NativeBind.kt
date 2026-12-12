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
 * binder of that version ([bindEnvironment]) and the extension sources of the toolchain. Null when [version] is not this `gokt`'s: the stubs follow the stdlib of their
 * compiler, so another toolchain binds itself (it ignores no field: the request then has no `"stubs"`).
 */
fun projectBinder(s: Settings, version: String, classpath: String, project: ResolvedProject, transitive: Boolean, tags: List<String>, goVersion: String?): GoBinder? {
    if (version != GOKT_VERSION) return null
    val cache = bindCacheDir(project.root)
    if (verboseOutput() && cache != join(project.root, "build", "gokt", "cache")) {
        note("binding cache $cache (shared by the projects of ${join(parentOf(parentOf(parentOf(cache))), "go.work")})")
    }
    return GoBinder(
        project.root, project.work, cache, transitive, project.config.bindExtra, tags, project.bindNonNull, bindEnvironment(s, version), goVersion, extSourcesOf(classpath),
        { line -> eprintln(line) },
    )
}

/** The files the compile reads, in the order of `ProjectLayout.sources`: the project's sources, its compiled tests, the libraries' sources. */
private fun compiledSources(project: ResolvedProject): List<String> = project.mainSources + project.testSources + project.libraries.flatMap { it.sources }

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
        return NativeStubs(binder.stubsFor(binder.request(sources), into))
    } catch (e: BinderUnknown) {
        note(e.message ?: "the bind module is unknown")
        return null
    } catch (e: Exception) {
        note("cannot bind the Go packages: ${e.message}")
        return null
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
        if (!all.same(sources)) binder.stubsFor(all, join(project.work, "bindings"))
    } catch (e: Exception) {
        if (verboseOutput()) note("the stubs of the tests were not written: ${e.message}")
    }
}
