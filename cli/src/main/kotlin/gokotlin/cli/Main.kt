package gokotlin.cli

import gokotlin.driver.Driver
import gokotlin.driver.GoBindings
import java.io.PrintStream
import java.nio.file.Path
import kotlin.system.exitProcess

private const val USAGE = "usage: gokt build | gokt run [-- args...]"

/** Result of [Gokt.build]: exit code 0 ok, 1 project or compile errors (already printed to the err stream). */
class BuildOutcome(val exitCode: Int, val layout: ProjectLayout?)

/** The build API of `gokt`; the CLI and the e2e runner (S5-10) call it in process. */
object Gokt {
    /**
     * Compiles the Kotlin project that contains [cwd] into its `gen/` directory: binds the Go packages that the sources import (cached below
     * `build/gokt`), generates the stubs, compiles, writes the Go files. Diagnostics and the `bind cache hit|miss` lines go to [err].
     */
    fun build(cwd: Path, err: PrintStream = System.err, bindDir: Path = defaultBindDir()): BuildOutcome {
        val layout = try { ProjectLayout.load(cwd) } catch (e: ProjectException) { err.println("gokt: ${e.message}"); return BuildOutcome(1, null) }
        val work = layout.root.resolve("build/gokt")
        val stubs = try {
            GoBindings(bindDir, work, layout.root) { err.println("gokt: $it") }.stubsFor("", layout.sources)
        } catch (e: Exception) {
            err.println("gokt: cannot bind the Go packages: ${e.message}"); return BuildOutcome(1, layout)
        }
        layout.root.resolve("gen").toFile().deleteRecursively()
        val result = Driver.compile(layout.sources, layout.outDir, layout.root, stubs = stubs, packageName = layout.goPackage)
        result.diagnostics.forEach(err::println)
        result.internalError?.let(err::println)
        if (!result.ok) {
            layout.root.resolve("gen").toFile().deleteRecursively()
            return BuildOutcome(if (result.exitCode == 1) 1 else 2, layout)
        }
        return BuildOutcome(0, layout)
    }

    /** `go run ./gen/cmd/<main> args`, stdio inherited (the program's stdout goes to [stdout] when given); returns the exit code of the program. */
    fun run(layout: ProjectLayout, args: List<String>, err: PrintStream = System.err, stdout: java.io.OutputStream? = null): Int {
        if (!layout.isProgram) { err.println("gokt: nothing to run: no file declares fun main"); return 1 }
        val pb = ProcessBuilder(listOf("go", "run", layout.goTarget) + args).directory(layout.root.toFile()).redirectInput(ProcessBuilder.Redirect.INHERIT).redirectError(ProcessBuilder.Redirect.INHERIT)
        if (stdout == null) pb.redirectOutput(ProcessBuilder.Redirect.INHERIT)
        pb.environment().putIfAbsent("GOWORK", "off")
        pb.environment().putIfAbsent("GOFLAGS", "-mod=mod")
        return try {
            val p = pb.start()
            if (stdout != null) p.inputStream.copyTo(stdout)
            p.waitFor()
        } catch (e: java.io.IOException) { err.println("gokt: cannot run go: ${e.message}. Is Go installed and on PATH?"); 127 }
    }

    fun defaultBindDir(): Path {
        val p = System.getenv("GOKT_BIND_DIR") ?: System.getProperty("gokt.bindDir")
        ?: throw ProjectException("the bind module is unknown: set GOKT_BIND_DIR to the bind/ directory of the gokotlin checkout")
        return Path.of(p)
    }
}

fun main(args: Array<String>) {
    val cmd = args.firstOrNull()
    if (cmd != "build" && cmd != "run") { System.err.println(USAGE); exitProcess(2) }
    val rest = args.drop(1)
    val passthrough = rest.indexOf("--").let { if (it >= 0) rest.drop(it + 1) else emptyList() }
    val outcome = try { Gokt.build(Path.of("").toAbsolutePath()) } catch (e: ProjectException) { System.err.println("gokt: ${e.message}"); exitProcess(1) }
    if (outcome.exitCode != 0) exitProcess(outcome.exitCode)
    if (cmd == "build") exitProcess(0)
    exitProcess(Gokt.run(outcome.layout!!, passthrough))
}
