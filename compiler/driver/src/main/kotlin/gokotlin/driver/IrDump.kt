package gokotlin.driver

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostics
import gokotlin.backend.Phases
import gokotlin.frontend.FrontendBridge
import gokotlin.frontend.FrontendOptions
import gokotlin.frontend.FrontendResult
import org.jetbrains.kotlin.ir.util.dump
import java.nio.file.Path

/** Debug aid: analyses [files] with the stdlib and prints the IR of the user files (all files with [all]), after the first [phases] lowerings when positive. Returns the exit code. */
fun irDump(files: List<Path>, all: Boolean, root: Path, out: Appendable, err: Appendable, phases: Int = 0): Int =
    when (val r = FrontendBridge.analyze(files, FrontendOptions(root = root))) {
        is FrontendResult.Failure -> {
            r.diagnostics.forEach { err.appendLine(it.render()) }
            1
        }
        is FrontendResult.Success -> {
            r.diagnostics.forEach { err.appendLine(it.render()) }
            if (phases > 0) { // `--phases=N`: the IR after the first N lowerings (all of them: a large N)
                val d = GoktDiagnostics()
                Phases.run(r.irModule, GoktContext(r.irBuiltIns, d), phases)
                d.all.forEach { err.appendLine(it.render()) }
            }
            (if (all) r.irModule.files else r.userFiles).forEach { out.appendLine(it.dump()) }
            0
        }
    }
