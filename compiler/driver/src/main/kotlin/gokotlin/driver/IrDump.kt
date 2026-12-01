package gokotlin.driver

import gokotlin.frontend.FrontendBridge
import gokotlin.frontend.FrontendOptions
import gokotlin.frontend.FrontendResult
import org.jetbrains.kotlin.ir.util.dump
import java.nio.file.Path

/** Debug aid: analyses [files] with the stdlib and prints the IR of the user files (all files with [all]). Returns the exit code. */
fun irDump(files: List<Path>, all: Boolean, root: Path, out: Appendable, err: Appendable): Int =
    when (val r = FrontendBridge.analyze(files, FrontendOptions(root = root))) {
        is FrontendResult.Failure -> {
            r.diagnostics.forEach { err.appendLine(it.render()) }
            1
        }
        is FrontendResult.Success -> {
            r.diagnostics.forEach { err.appendLine(it.render()) }
            (if (all) r.irModule.files else r.userFiles).forEach { out.appendLine(it.dump()) }
            0
        }
    }
