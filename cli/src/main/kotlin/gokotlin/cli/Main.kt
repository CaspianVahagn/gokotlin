package gokotlin.cli

import gokotlin.driver.Driver
import gokotlin.driver.LibraryBuild
import gokotlin.driver.LibraryCache
import gokotlin.driver.LibraryInput
import gokotlin.driver.LinePaths
import gokotlin.driver.SourceFactsCache
import gokotlin.driver.StubClosure
import java.io.PrintStream
import java.nio.file.Path
import kotlin.system.exitProcess

/**
 * The compile of the JVM (P-252c: the native `gokt` resolves, binds, decides and runs everything else, ADR-0033 amendment "P-252"): the parse-based layout ([ProjectLayout.of]),
 * [Driver.compile] and the pruning of `gen/`, for a compile request ([CompileMain]). P-260: the JVM binds nothing; the stubs are the native `gokt`'s, named in the request.
 */
object Gokt {
    /** P-198e: the library cache of a build ([LibraryBuild]): the shared `build/gokt/cache` of the workspace ([dir]), whether it is read ([read], false for `--no-cache`), the build [tags]. */
    class LibraryCacheUse(val dir: Path, val read: Boolean, val tags: List<String>)

    /**
     * The compile of a resolved [layout] into [gen] (the part of a build after the project resolution, the `go.mod` preparation and the binding, which the native `gokt` did):
     * [Driver.compile] with the [stubs] the request names into a staging tree ([StagedGen]), the diagnostics on [err], then `gen/` brought to the files of this compile; a failed compile
     * leaves `gen/` as it was (P-451).
     * [resources] is the directory the `@GoEmbed` patterns of the project resolve against. Returns 0, 1 (project or compile errors) or 2 (an internal error).
     * P-198e (ADR-0045 B'): a project with libraries compiles them alone, once per key of the library cache [libraries], and the program against their headers ([LibraryBuild]);
     * the library's Go is copied into `gen/`.
     */
    internal fun compile(
        layout: ProjectLayout, stubs: List<Path>, err: PrintStream, env: Map<String, String>, gen: Path, resources: Path, linePaths: LinePaths, exportCheck: Boolean,
        libraries: LibraryCacheUse? = null, devirtualize: Boolean = false,
    ): Int {
        // P-451 (MQ-020): the compile writes a staging tree next to gen/ (the same depth, so that the relative `//line` paths are those of gen/) and gen/ gets it only when the
        // compile succeeded: a failed or interrupted build leaves the last good gen/ as it was
        val stage = StagedGen.create(gen)
        var keep = false
        try {
            val result = if (layout.libraries.isEmpty()) {
                Driver.compile(layout.sources, stage.path(layout.outDir), layout.root, stubs = stubs, packageName = layout.goPackage, packages = stage.targets(layout::target), linePaths = linePaths, env = env, testSources = layout.testSources.toSet(), exportCheck = exportCheck, marksDir = stage.dir, resources = resources, fixtureSources = layout.fixtureSources.toSet(), closedWorld = devirtualize)
            } else {
                val use = libraries ?: LibraryCacheUse(layout.root.resolve("build/gokt/cache"), true, layout.config.buildTags)
                compileWithLibraries(layout, stubs, env, stage, resources, linePaths, exportCheck, use, devirtualize)
            }
            result.diagnostics.forEach(err::println)
            // P-401: how many calls the closed world of a `--prod` build made direct, and why the others of a closed class stayed interface calls
            result.closedWorldSummary?.takeIf { result.ok && gokotlin.driver.verboseEnabled(env) }?.let { err.println("gokt: closed world (--prod): $it") }
            result.internalError?.let(err::println)
            if (!result.ok) {
                // an internal error leaves the staging tree: it holds the Go that gofmt rejected
                keep = result.exitCode != 1
                return if (result.exitCode == 1) 1 else 2
            }
            // P-188: only the files whose bytes changed are written and the rest of gen/ is removed (gen/ is a source root of the IDE, a rewritten file is indexed again)
            stage.publish(result.outputs)
            return 0
        } finally {
            if (!keep) stage.delete()
        }
    }

    /** P-198e: [LibraryBuild] for [layout]: each library with the binding stubs it reaches ([StubClosure]) and the libraries it uses (its `gokt.yaml`, transitively). */
    private fun compileWithLibraries(layout: ProjectLayout, stubs: List<Path>, env: Map<String, String>, stage: StagedGen, resources: Path, linePaths: LinePaths, exportCheck: Boolean, use: LibraryCacheUse, devirtualize: Boolean): gokotlin.driver.CompileResult {
        val work = layout.root.resolve("build/gokt")
        val librarySources = layout.librarySources
        // the parse of the stubs and the libraries' sources, kept by content like the project's (P-206): only a new or changed stub is parsed
        val facts = SourceFactsCache.facts(work.resolve(LIBRARY_FACTS), ProjectLayout.toolchainKey, (layout.libraries.flatMap { it.sources } + stubs).distinct())
        val fixtures = layout.fixtureSources.toSet()
        val byModule = layout.libraries.associateBy { it.module }
        val direct = layout.libraries.associate { lib ->
            val config = try { gokotlin.driver.ProjectConfig.load(lib.dir) } catch (e: Exception) { gokotlin.driver.ProjectConfig() }
            lib.name to config.dependencies.mapNotNull { d -> d.module?.let { byModule[it]?.name } }.filter { it != lib.name }
        }
        fun closure(name: String): List<String> {
            val out = LinkedHashSet<String>()
            val todo = ArrayDeque(direct[name].orEmpty())
            while (todo.isNotEmpty()) { val n = todo.removeFirst(); if (n != name && out.add(n)) todo.addAll(direct[n].orEmpty()) }
            return out.toList()
        }
        val inputs = layout.libraries.map { lib ->
            LibraryInput(
                lib.name, lib.dir, lib.sources, lib.resourcesDir, lib.dir.resolve("gokt.yaml"), StubClosure.of(lib.sources, stubs) { facts.getValue(it) }, closure(lib.name),
                lib.sources.filter { it in fixtures }.toSet(),
            )
        }
        val program = layout.sources.filter { it !in librarySources }
        return LibraryBuild.compile(
            program, layout.root, stage.dir, "${layout.modulePath}/gen", layout.goPackage, stage.targets(layout::target), stubs, inputs, use.dir, use.read, ProjectLayout.toolchainKey, use.tags,
            work.resolve(LIBRARY_DEMANDS), linePaths, env, layout.testSources.toSet(), layout.fixtureSources.filter { it !in librarySources }.toSet(), exportCheck, resources, devirtualize,
        ).result
    }

    /** P-198e: the parse facts of the libraries' sources and the stubs ([StubClosure]) below `build/gokt`. */
    const val LIBRARY_FACTS = "library-facts"

    /** P-198e: the demand of the program on its libraries at its last build, the first guess of the next ([LibraryCache.writeMemo]), below `build/gokt`. */
    const val LIBRARY_DEMANDS = "library-demands"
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
