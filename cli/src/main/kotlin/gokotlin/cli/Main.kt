package gokotlin.cli

import gokotlin.driver.Driver
import gokotlin.driver.LinePaths
import java.io.PrintStream
import java.nio.file.Path
import kotlin.system.exitProcess

/**
 * The compile of the JVM (P-252c: the native `gokt` resolves, binds, decides and runs everything else, ADR-0033 amendment "P-252"): the parse-based layout ([ProjectLayout.of]),
 * [Driver.compile] and the pruning of `gen/`, for a compile request ([CompileMain]). P-260: the JVM binds nothing; the stubs are the native `gokt`'s, named in the request.
 */
object Gokt {
    /**
     * The compile of a resolved [layout] into [gen] (the part of a build after the project resolution, the `go.mod` preparation and the binding, which the native `gokt` did):
     * [Driver.compile] with the [stubs] the request names, the diagnostics on [err], then `gen/` pruned to the files of this compile, or removed when the compile failed.
     * [resources] is the directory the `@GoEmbed` patterns of the project resolve against. Returns 0, 1 (project or compile errors) or 2 (an internal error).
     */
    internal fun compile(
        layout: ProjectLayout, stubs: List<Path>, err: PrintStream, env: Map<String, String>, gen: Path, resources: Path, linePaths: LinePaths, exportCheck: Boolean,
    ): Int {
        // P-188: gen/ is not deleted first; the compile writes only the files whose bytes changed and the rest is removed below (gen/ is a source root of the IDE, a rewritten file is indexed again)
        val result = Driver.compile(layout.sources, layout.outDir, layout.root, stubs = stubs, packageName = layout.goPackage, packages = layout::target, linePaths = linePaths, env = env, testSources = layout.testSources.toSet(), exportCheck = exportCheck, marksDir = gen, resources = resources, libraryFiles = layout.libraryOf, libraryResources = layout.libraryResources, fixtureSources = layout.fixtureSources.toSet())
        result.diagnostics.forEach(err::println)
        result.internalError?.let(err::println)
        if (!result.ok) {
            gen.toFile().deleteRecursively()
            return if (result.exitCode == 1) 1 else 2
        }
        gokotlin.driver.OutputFiles.prune(gen, result.outputs, removeEmptyRoot = true)
        return 0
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
