package gokotlin.cli

import java.io.OutputStream
import java.io.PrintStream
import java.nio.file.Path

/**
 * The command line of `gokt-jvm`: `--help`, `--version` and the table ([CommandTable]) here; every command runs the native `gokt` ([NativeGokt], P-252c, ADR-0033 amendment
 * "P-252"), which resolves the project and hands its compile requests back to this JVM ([CompileMain.run]). Returns exit codes instead of exiting, so that tests run every command
 * in process.
 */
object Cli {
    /**
     * `--verbose` (P-132, Q423) is `GOKT_VERBOSE=1`: it is taken from anywhere before a `--` and the environment gets the variable. Returns the arguments without it and the environment.
     * The native `gokt` does the same before it starts this CLI.
     */
    fun withVerbose(args: List<String>, env: Map<String, String>): Pair<List<String>, Map<String, String>> {
        val dashes = args.indexOf("--").let { if (it < 0) args.size else it }
        if ("--verbose" !in args.take(dashes)) return Pair(args, env)
        return Pair(args.take(dashes).filter { it != "--verbose" } + args.drop(dashes), env + ("GOKT_VERBOSE" to "1"))
    }

    /**
     * Runs `gokt` with [args] in [cwd]: messages to [out], problems to [err]; the program of `run` writes to [programOut] (null: [out]). Returns the exit code (0 ok, 1 project or
     * compile error, 2 usage or internal error; `run`, `test` and `debug` return the one of the program, `go test` or Delve).
     */
    fun execute(args: List<String>, cwd: Path = Path.of("").toAbsolutePath(), out: PrintStream = System.out, err: PrintStream = System.err, programOut: OutputStream? = null, env: Map<String, String> = System.getenv()): Int {
        val (rest, verboseEnv) = withVerbose(args, env)
        return dispatch(rest, cwd, out, err, programOut, verboseEnv)
    }

    private fun dispatch(args: List<String>, cwd: Path, out: PrintStream, err: PrintStream, programOut: OutputStream?, env: Map<String, String>): Int {
        val first = args.firstOrNull()
        if (first == null) { err.print(CommandTable.usage()); return 2 }
        if (first == "--help" || first == "-h" || first == "help") { out.print(CommandTable.usage()); return 0 }
        if (first == "--version") { out.println(BuildInfo.line); return 0 }
        val command = CommandTable.find(first) ?: run { err.println("gokt: unknown command '$first'"); err.print(CommandTable.usage()); return 2 }
        val rest = args.drop(1)
        val beforeDashes = rest.takeWhile { it != "--" }
        if ("--help" in beforeDashes || "-h" in beforeDashes) { out.print(CommandTable.help(command)); return 0 }
        // P-252d: init, add (--move-root) and clean exist once, in the native gokt; its usage errors are its own
        if (command.name in NativeGokt.commands) return NativeGokt.forward(listOf(command.name) + rest, cwd, out, err, env, programOut = programOut)
        // P-252c: every other command is the native gokt's too; it sends the compile back here (one implementation of the resolution, ADR-0033 amendment P-252)
        val commandEnv = bindDirFromProperty(env)
        return NativeGokt.forward(listOf(first) + rest, cwd, out, err, commandEnv, programOut = programOut) { request, compileErr -> CompileMain.run(request, compileErr, commandEnv) }
    }

    /** The unit tests name the bind module with the system property `gokt.bindDir` (P-85); the native `gokt` reads `GOKT_BIND_DIR`. */
    private fun bindDirFromProperty(env: Map<String, String>): Map<String, String> {
        if (!env["GOKT_BIND"].isNullOrBlank() || !env["GOKT_BIND_DIR"].isNullOrBlank()) return env
        val dir = System.getProperty("gokt.bindDir")?.takeIf { it.isNotBlank() } ?: return env
        return env + ("GOKT_BIND_DIR" to dir)
    }
}
