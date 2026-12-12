package gokotlin.cli

import gokotlin.driver.Driver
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
     * The compile of an export: [Driver.compile] with the [stubs] the native `gokt` bound (P-252c) in export mode (`--export-check`) into
     * [stage] with the export targets ([ProjectLayout.exportTarget]: `<module>/<Kotlin package path>`, the program's package in [ProjectLayout.EXPORT_PROGRAM_DIR]) and
     * `.gokt-marks` there. Returns 0, 1 (project or compile errors, on [err]) or 2 (an internal error).
     */
    internal fun compile(
        layout: ProjectLayout, stubs: List<Path>, stage: Path, resources: Path, linePaths: LinePaths, err: PrintStream, env: Map<String, String>,
    ): Int {
        val result = Driver.compile(layout.sources, stage, layout.root, stubs = stubs, packageName = layout.goPackage, packages = { layout.exportTarget(it, stage) }, linePaths = linePaths, env = env, exportCheck = true, marksDir = stage, resources = resources, libraryFiles = layout.libraryOf, libraryResources = layout.libraryResources)
        result.diagnostics.forEach(err::println)
        result.internalError?.let(err::println)
        if (!result.ok) return if (result.exitCode == 1) 1 else 2
        return 0
    }
}
