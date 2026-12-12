package gokotlin.cli

import gokotlin.driver.Driver
import gokotlin.driver.GoBindings
import gokotlin.driver.LinePaths
import gokotlin.driver.verboseEnabled
import java.io.PrintStream
import java.nio.file.Path
import kotlin.system.exitProcess

/**
 * The compile of the JVM (P-252c: the native `gokt` resolves, binds, decides and runs everything else, ADR-0033 amendment "P-252"): the parse-based layout ([ProjectLayout.of]),
 * [Driver.compile] and the pruning of `gen/`, for a compile request ([CompileMain]). The binder ([GoBindings]) runs only for a request without stubs.
 */
object Gokt {
    /**
     * The compile of a resolved [layout] into [gen] (the part of a build after the project resolution and the `go.mod` preparation, which the native `gokt` did): the stubs it
     * names ([givenStubs]; without them the stubs of the sources, P-173: of the tests too when they bind more, for the IDE), [Driver.compile], the diagnostics on [err], then
     * `gen/` pruned to the files of this compile, or removed when the compile failed. [resources] is the directory the `@GoEmbed` patterns of the project resolve against.
     * Returns 0, 1 (project or compile errors) or 2 (an internal error).
     */
    internal fun compile(
        layout: ProjectLayout, bindings: GoBindings?, err: PrintStream, env: Map<String, String>, gen: Path, resources: Path, linePaths: LinePaths, exportCheck: Boolean,
        givenStubs: List<Path>? = null,
    ): Int {
        val work = layout.root.resolve("build/gokt")
        // P-253: the native gokt bound the packages of a compile request and wrote the stubs (and the IDE's set after the compile); [bindings] is null then
        val stubs = givenStubs ?: run {
            checkNotNull(bindings) { "a compile without stubs needs the bindings" }
            // P-173 / P-188: the compile sees the stubs of the sources alone; when the tests bind more, those go to a directory of their own and the IDE's (sources and tests) is written once, below
            val compileStubs = if (testsBindMore(layout, bindings)) work.resolve(COMPILE_STUBS) else null.also { work.resolve(COMPILE_STUBS).toFile().deleteRecursively() }
            stubsFor(layout, err, bindings, compileStubs) ?: return 1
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
     * bound. [into]: the stubs directory, null for the IDE's.
     */
    internal fun stubsFor(layout: ProjectLayout, err: PrintStream, bindings: GoBindings, into: Path?): List<Path>? =
        try {
            val blank = bindings.blankImportProblems(layout.sources, layout.root)
            if (blank.isNotEmpty()) { blank.forEach(err::println); null } else bindings.stubsFor("", bindings.request(layout.sources), into)
        } catch (e: ProjectException) {
            err.println("gokt: ${e.message}"); null
        } catch (e: Exception) {
            err.println("gokt: cannot bind the Go packages: ${e.message}"); null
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

    /** The binder of [layout]; [cache] is the binding cache the compile request names. */
    internal fun bindingsOf(layout: ProjectLayout, err: PrintStream, bindDir: Path?, transitive: Boolean, env: Map<String, String>, tags: List<String>, cache: Path): GoBindings {
        if (verboseEnabled(env) && cache != layout.root.resolve("build/gokt/cache")) err.println("gokt: binding cache $cache (shared by the projects of ${cache.parent.parent.parent.resolve("go.work")})")
        return GoBindings(bindDir ?: defaultBindDir(env), layout.root.resolve("build/gokt"), layout.root, transitive, { err.println("gokt: $it") }, layout.config.bindExtra, env, tags, layout.bindNonNull, cache)
    }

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

    /** The `bind` module of the checkout (`GOKT_BIND_DIR`, the system property `gokt.bindDir`), or the empty path when a prebuilt `gokt-bind` is named (`GOKT_BIND`). */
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
    // the process' own stdin / stdout / stderr: the native gokt gets them as they are (a terminal stays a terminal)
    NativeGokt.processStreams = true
    val code = Cli.execute(argv, env = commandEnv)
    // P-250: a missing or refused start-up cache is created in the background for the next command
    AotCache.afterCommand(argv, commandEnv)
    exitProcess(code)
}
