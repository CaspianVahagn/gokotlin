package gokotlin.driver

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostics
import gokotlin.backend.IrToGo
import gokotlin.backend.Phases
import gokotlin.frontend.FrontendBridge
import gokotlin.frontend.FrontendOptions
import gokotlin.frontend.FrontendResult
import gokotlin.frontend.Severity
import gokotlin.goast.Gofmt
import gokotlin.goast.GofmtException
import gokotlin.goast.LineDirectivePolicy
import gokotlin.goast.Printer
import java.nio.file.Files
import java.nio.file.Path

/** Outcome of [Driver.compile]. [exitCode]: 0 ok, 1 diagnostics (frontend or gokotlin), 2 internal error. */
class CompileResult(
    val exitCode: Int,
    /** Rendered diagnostics of user files in report order (`file.kt:3:5: error: ...`); also warnings. */
    val diagnostics: List<String>,
    /** Written `.go` files, in generation order. */
    val files: List<Path>,
    /** Set for exit code 2. */
    val internalError: String? = null,
) {
    val ok: Boolean get() = exitCode == 0
}

/** How `//line` directives spell the `.kt` path (Q3, docs/debugging.md). */
enum class LinePaths { RELATIVE, ABSOLUTE }

/** The compile sequence of spec 01-pipeline.md: analyze, lower, generate, print, gofmt, write. Deterministic. */
object Driver {
    /**
     * Compiles [sources] into `<outDir>/<kt basename>.go`, all in Go package `main` (package mapping is S1-10 / S8-01).
     * Paths in diagnostics and (with [LinePaths.RELATIVE]) in `//line` directives are rendered relative to [root] when
     * the source lies below it, with forward slashes; [LinePaths.ABSOLUTE] writes absolute paths (machine specific). [stubs] are the Go binding stubs of
     * `StubGenerator` (S5-04): analysed with the program, no Go is generated for them. [packageName] is the Go package of every written file (`gokt build`, S8-01).
     */
    fun compile(sources: List<Path>, outDir: Path, root: Path? = null, linePaths: LinePaths = LinePaths.RELATIVE, stubs: List<Path> = emptyList(), packageName: String = "main"): CompileResult {
        val fe = FrontendBridge.analyze(sources, FrontendOptions(root = root, stubSources = stubs))
        // stdlib diagnostics are not the user's business (Q28)
        val feLines = fe.diagnostics.filter { it.file?.startsWith("<stdlib>/") != true }
        if (fe !is FrontendResult.Success || fe.diagnostics.any { it.severity == Severity.ERROR && it.file?.startsWith("<stdlib>/") != true }) {
            return CompileResult(1, feLines.map { it.render() }, emptyList())
        }
        fun rel(f: String): String = runCatching { Path.of(f) }.getOrNull()?.takeIf { root != null && it.startsWith(root) }?.let { root!!.relativize(it).toString() } ?: f
        val rendered = feLines.map { it.render() }

        val names = HashSet<String>()
        for (f in fe.userFiles) {
            val out = goFileName(f.fileEntry.name)
            if (!names.add(out)) return CompileResult(1, rendered + "${rel(f.fileEntry.name)}: error: two sources produce the same output file '$out'", emptyList())
        }

        val diagnostics = GoktDiagnostics()
        val ctx = GoktContext(fe.irBuiltIns, diagnostics)
        Phases.run(fe.irModule, ctx)
        val goFiles = if (diagnostics.hasErrors) emptyList() else IrToGo(diagnostics, packageName).generate(fe.userFiles)
        if (diagnostics.hasErrors) return CompileResult(1, rendered + diagnostics.all.map { it.copy(file = it.file?.let(::rel)).render() }, emptyList())

        Files.createDirectories(outDir)
        fun linePath(f: String): String {
            val abs = runCatching { Path.of(f).toAbsolutePath().normalize() }.getOrNull() ?: return f
            val shown = if (linePaths == LinePaths.RELATIVE && root != null && abs.startsWith(root.toAbsolutePath().normalize())) root.toAbsolutePath().normalize().relativize(abs) else abs
            return shown.toString().replace('\\', '/')
        }
        val printer = Printer(LineDirectivePolicy.onChange(::linePath))
        val written = ArrayList<Path>()
        val gofmt = Gofmt()
        for ((irFile, goFile) in fe.userFiles.zip(goFiles)) {
            val target = outDir.resolve(goFileName(irFile.fileEntry.name))
            val raw = printer.print(goFile)
            val text = try {
                gofmt.format(raw)
            } catch (e: GofmtException) {
                Files.writeString(target, raw) // dump what we printed so the bug can be inspected
                return CompileResult(2, rendered, written, "internal error: gofmt rejected the generated ${target.fileName}: ${e.message}")
            }
            Files.writeString(target, text)
            written.add(target)
        }
        return CompileResult(0, rendered + diagnostics.all.map { it.copy(file = it.file?.let(::rel)).render() }, written)
    }

    /** `dir/Hello.kt` -> `Hello.go` */
    fun goFileName(ktPath: String): String = ktPath.substringAfterLast('/').substringBeforeLast('.') + ".go"
}
