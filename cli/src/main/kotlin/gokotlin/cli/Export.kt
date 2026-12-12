package gokotlin.cli

import gokotlin.driver.Driver
import gokotlin.driver.GoBindings
import gokotlin.driver.LinePaths
import java.io.PrintStream
import java.nio.file.Path

/**
 * The compile of `gokt export --out <dir>` (P-44, ADR-0030 #10 to #12, spec S6.7 / S6.9): the library as a self-contained Go module tree that a Go developer `go get`s without
 * Kotlin or a JDK. The native `gokt` packages the tree (`launcher/src/main/kotlin/NativeExport.kt`, P-252b: the staging directory, `go.mod`, `go.sum`, `api.txt`, the README,
 * `--check` and the comparison with `--out`); the JVM compiles a request whose targets are the staging directory ([CompileMain]).
 */
object Export {
    /**
     * The compile of an export: [stubs] (the native `gokt` bound them, P-252c; null: bound here with [bindings]), then [Driver.compile] in export mode (`--export-check`) into
     * [stage] with the export targets ([ProjectLayout.exportTarget]: `<module>/<Kotlin package path>`, the program's package in [ProjectLayout.EXPORT_PROGRAM_DIR]) and
     * `.gokt-marks` there. Returns 0, 1 (project or compile errors, on [err]) or 2 (an internal error).
     */
    internal fun compile(
        layout: ProjectLayout, bindings: GoBindings?, stubs: List<Path>?, stage: Path, resources: Path, linePaths: LinePaths, err: PrintStream, env: Map<String, String>,
    ): Int {
        val compileStubs = stubs ?: Gokt.stubsFor(layout, err, checkNotNull(bindings) { "an export without stubs needs the bindings" }, null) ?: return 1
        val result = Driver.compile(layout.sources, stage, layout.root, stubs = compileStubs, packageName = layout.goPackage, packages = { layout.exportTarget(it, stage) }, linePaths = linePaths, env = env, exportCheck = true, marksDir = stage, resources = resources, libraryFiles = layout.libraryOf, libraryResources = layout.libraryResources)
        if (bindings != null) Gokt.testStubsAfterBuild(layout, bindings, err, env) // P-173: the IDE keeps the stubs of the tests
        result.diagnostics.forEach(err::println)
        result.internalError?.let(err::println)
        if (!result.ok) return if (result.exitCode == 1) 1 else 2
        return 0
    }
}
