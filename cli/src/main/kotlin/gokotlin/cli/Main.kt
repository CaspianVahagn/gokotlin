package gokotlin.cli

import gokotlin.driver.Driver
import gokotlin.driver.GoBindings
import gokotlin.driver.LinePaths
import java.io.PrintStream
import java.nio.file.Path
import kotlin.system.exitProcess

private const val USAGE = "usage: gokt build [--debug] | gokt run [-- args...] | gokt debug [--listen host:port] [--break File.kt:line]... [-- args...] | gokt stubs [--sources <dir>... --work <dir>] | gokt init [dir] [--module <go module path>] [--name <app>] [--force] [--local-rt <gokotlin checkout>/rt]"

/** Result of [Gokt.build]: exit code 0 ok, 1 project or compile errors (already printed to the err stream). */
class BuildOutcome(val exitCode: Int, val layout: ProjectLayout?)

/** The build API of `gokt`; the CLI and the e2e runner (S5-10) call it in process. */
object Gokt {
    /**
     * Compiles the Kotlin project that contains [cwd] into its `gen/` directory: binds the Go packages that the sources import (cached below
     * `build/gokt`), generates the stubs, compiles, writes the Go files. Diagnostics and the `bind cache hit|miss` lines go to [err]. With [debug] (S8-08) the `//line`
     * directives hold absolute paths (Delve and an IDE open the `.kt` from there); such files are machine specific and never committed.
     */
    fun build(cwd: Path, err: PrintStream = System.err, bindDir: Path = defaultBindDir(), debug: Boolean = false): BuildOutcome {
        val layout = try { ProjectLayout.load(cwd) } catch (e: ProjectException) { err.println("gokt: ${e.message}"); return BuildOutcome(1, null) }
        val work = layout.root.resolve("build/gokt")
        val bindings = GoBindings(bindDir, work, layout.root) { err.println("gokt: $it") }
        val stubs = try {
            val blank = bindings.blankImportProblems(layout.sources, layout.root)
            if (blank.isNotEmpty()) { blank.forEach(err::println); return BuildOutcome(1, layout) }
            bindings.stubsFor("", layout.sources)
        } catch (e: Exception) {
            err.println("gokt: cannot bind the Go packages: ${e.message}"); return BuildOutcome(1, layout)
        }
        layout.root.resolve("gen").toFile().deleteRecursively()
        val result = Driver.compile(layout.sources, layout.outDir, layout.root, stubs = stubs, packageName = layout.goPackage, packages = layout::target, linePaths = if (debug) LinePaths.ABSOLUTE else LinePaths.RELATIVE)
        result.diagnostics.forEach(err::println)
        result.internalError?.let(err::println)
        if (!result.ok) {
            layout.root.resolve("gen").toFile().deleteRecursively()
            return BuildOutcome(if (result.exitCode == 1) 1 else 2, layout)
        }
        return BuildOutcome(0, layout)
    }

    /**
     * `gokt stubs` (S8-03): writes the Go binding stubs of the project that contains [cwd] (the same files `build` hands to the frontend) without compiling,
     * so that an IDE sees the `go.*` packages. Returns the directory that holds `go/` (a source root), `build/gokt/bindings` of the project, or null on failure.
     */
    fun stubs(cwd: Path, err: PrintStream = System.err, bindDir: Path = defaultBindDir()): Path? {
        val layout = try { ProjectLayout.load(cwd) } catch (e: ProjectException) { err.println("gokt: ${e.message}"); return null }
        return stubsOf(layout.sources, layout.root.resolve("build/gokt"), layout.root, err, bindDir)
    }

    /** The stubs of loose sources (the repository's golden cases, which have no go.mod): the offline standard-library module below [work]. */
    fun stubs(sourceDirs: List<Path>, work: Path, err: PrintStream = System.err, bindDir: Path = defaultBindDir()): Path? {
        val sources = sourceDirs.flatMap { d -> java.nio.file.Files.walk(d).use { s -> s.filter { it.toString().endsWith(".kt") && java.nio.file.Files.isRegularFile(it) }.sorted().toList() } }
        return stubsOf(sources, work, null, err, bindDir)
    }

    private fun stubsOf(sources: List<Path>, work: Path, moduleDir: Path?, err: PrintStream, bindDir: Path): Path? = try {
        GoBindings(bindDir, work, moduleDir) { err.println("gokt: $it") }.stubsFor("", sources)
        work.resolve("bindings").also { java.nio.file.Files.createDirectories(it) }
    } catch (e: Exception) {
        err.println("gokt: cannot bind the Go packages: ${e.message}"); null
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
        // a prebuilt gokt-bind (GOKT_BIND, set by the Gradle plugin) needs no bind sources; the path is then never read
        ?: System.getenv("GOKT_BIND")?.takeIf { it.isNotBlank() && java.io.File(it).isFile }?.let { return Path.of("") }
        ?: throw ProjectException("the bind module is unknown: set GOKT_BIND_DIR to the bind/ directory of the gokotlin checkout")
        return Path.of(p)
    }
}

fun main(args: Array<String>) {
    val cmd = args.firstOrNull()
    if (cmd == "stubs") {
        val rest = args.drop(1)
        fun values(flag: String) = rest.indices.filter { rest[it] == flag }.mapNotNull { rest.getOrNull(it + 1) }
        val sources = values("--sources")
        val dir = if (sources.isEmpty()) Gokt.stubs(Path.of("").toAbsolutePath()) else {
            val work = values("--work").singleOrNull() ?: run { System.err.println("gokt: stubs --sources needs --work <dir>"); exitProcess(2) }
            Gokt.stubs(sources.map { Path.of(it).toAbsolutePath() }, Path.of(work).toAbsolutePath())
        }
        if (dir == null) exitProcess(1)
        println(dir)
        exitProcess(0)
    }
    if (cmd == "init") {
        val opts = Init.parse(args.drop(1)) ?: run { System.err.println(USAGE); exitProcess(2) }
        exitProcess(try { Init.run(opts) } catch (e: ProjectException) { System.err.println("gokt: ${e.message}"); 1 })
    }
    if (cmd != "build" && cmd != "run" && cmd != "debug") { System.err.println(USAGE); exitProcess(2) }
    val rest = args.drop(1)
    val dashes = rest.indexOf("--")
    val passthrough = if (dashes >= 0) rest.drop(dashes + 1) else emptyList()
    val flags = if (dashes >= 0) rest.take(dashes) else rest
    val allowed = when (cmd) { "build" -> setOf("--debug"); "debug" -> setOf("--listen", "--break"); else -> emptySet() }
    flags.firstOrNull { it.startsWith("--") && it !in allowed }?.let { System.err.println("gokt: unknown option '$it'\n$USAGE"); exitProcess(2) }
    val debug = cmd == "debug" || "--debug" in flags
    val outcome = try { Gokt.build(Path.of("").toAbsolutePath(), debug = debug) } catch (e: ProjectException) { System.err.println("gokt: ${e.message}"); exitProcess(1) }
    if (outcome.exitCode != 0) exitProcess(outcome.exitCode)
    val layout = outcome.layout!!
    when (cmd) {
        "run" -> exitProcess(Gokt.run(layout, passthrough))
        "debug" -> exitProcess(debugCommand(layout, flags, passthrough))
        else -> if (debug) {
            if (!layout.isProgram) { println("gokt: a library has no binary; the generated Go carries absolute //line paths"); exitProcess(0) }
            println(Debugger.compile(layout) ?: exitProcess(1))
        }
    }
    exitProcess(0)
}

/** `gokt debug` (S8-08): the debug-path build is done; compile with `-N -l`, start headless Delve, print how to attach, stay until it ends. Returns the exit code. */
private fun debugCommand(layout: ProjectLayout, flags: List<String>, args: List<String>): Int {
    val listens = ArrayList<String>()
    val breaks = ArrayList<String>()
    var i = 0
    while (i < flags.size) {
        val target = when (flags[i]) { "--listen" -> listens; "--break" -> breaks; else -> { System.err.println("gokt: unexpected argument '${flags[i]}'\n$USAGE"); return 2 } }
        target += flags.getOrNull(i + 1) ?: run { System.err.println("gokt: ${flags[i]} needs a value"); return 2 }
        i += 2
    }
    val bin = Debugger.compile(layout) ?: return 1
    val session = Debugger.start(layout, bin, DebugOptions(listens.lastOrNull() ?: DebugOptions().listen, breaks, args)) ?: return 1
    System.err.println(Debugger.attachInstructions(session))
    return session.awaitExit()
}
