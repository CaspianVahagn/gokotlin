package gokotlin.cli

import java.io.OutputStream
import java.io.PrintStream
import java.nio.file.Path

/** The command line of `gokt`: parsing against [CommandTable], then the commands. Returns exit codes instead of exiting, so that tests run every command in process. */
object Cli {
    /** The options of one command line, checked against the table: `--name value` and `--name=value` both work, `--help` is handled before. */
    private class Parsed(val flags: Map<String, List<String>>, val positional: List<String>, val program: List<String>) {
        fun has(name: String) = name in flags
        fun last(name: String): String? = flags[name]?.lastOrNull()
        fun all(name: String): List<String> = flags[name].orEmpty()
    }

    private class UsageError(message: String) : Exception(message)

    private fun parse(c: Command, args: List<String>): Parsed {
        val dashes = args.indexOf("--")
        if (dashes >= 0 && !c.passthrough) throw UsageError("gokt ${c.name} takes no program arguments after --")
        val rest = if (dashes >= 0) args.take(dashes) else args
        val flags = LinkedHashMap<String, MutableList<String>>()
        val positional = ArrayList<String>()
        var i = 0
        while (i < rest.size) {
            val a = rest[i++]
            if (!a.startsWith("--")) {
                if (!c.positional || positional.isNotEmpty()) throw UsageError("unexpected argument '$a' for gokt ${c.name}")
                positional += a
                continue
            }
            val name = a.substringBefore('=')
            val flag = c.flags.firstOrNull { it.name == name } ?: throw UsageError("unknown option '$a' for gokt ${c.name}")
            if (flag.value == null) {
                if ('=' in a) throw UsageError("${flag.name} takes no value")
                flags.getOrPut(name) { ArrayList() } += ""
            } else {
                val v = if ('=' in a) a.substringAfter('=') else rest.getOrNull(i++)?.takeIf { !it.startsWith("--") } ?: throw UsageError("${flag.name} needs a value ${flag.value}")
                flags.getOrPut(name) { ArrayList() } += v
            }
        }
        return Parsed(flags, positional, if (dashes >= 0) args.drop(dashes + 1) else emptyList())
    }

    /** `--bind-transitive=<0|1>`; null when absent (then `GOKT_BIND_TRANSITIVE`, `gokt.yaml`, on: [Gokt.resolveBindTransitive]). */
    private fun bindTransitive(p: Parsed): Boolean? = when (val v = p.last("--bind-transitive")) {
        null -> null
        "1" -> true
        "0" -> false
        else -> throw UsageError("--bind-transitive needs 0 or 1, got '$v'")
    }

    /** `--tags a,b`; null when absent (then `GOKT_TAGS`, `build.tags` of `gokt.yaml`: [Gokt.resolveTags]). */
    private fun tags(p: Parsed): List<String>? = p.last("--tags")?.let { v -> try { Gokt.parseTags(v, "--tags") } catch (e: ProjectException) { throw UsageError(e.message ?: "bad --tags") } }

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
     * Runs `gokt` with [args] in [cwd]: messages to [out], problems to [err]; the program of `run` writes to [programOut] (null: this process' stdout). Returns the exit code
     * (0 ok, 1 project or compile error, 2 usage or internal error; `run` and `debug` return the one of the program).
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
        try {
            val p = if (command.name == "init" || command.name == "add") null else parse(command, rest)
            return when (command.name) {
                "init" -> {
                    val opts = Init.parse(rest, err) ?: run { err.println("usage: gokt ${command.name} ${command.synopsis}  (gokt init --help)"); return 2 }
                    // the directory is relative to [cwd] (the working directory of a process; a test passes another)
                    val dir = InitOptions(cwd.resolve(opts.dir), opts.module, opts.name, opts.force, opts.localRt?.let { cwd.resolve(it) }, opts.version, opts.mavenLocal, opts.workspace)
                    try { Init.run(dir, out, err) } catch (e: ProjectException) { err.println("gokt: ${e.message}"); 1 }
                }
                "add" -> {
                    val opts = Add.parse(rest, err) ?: run { err.println("usage: gokt add ${Add.USAGE}  (gokt add --help)"); return 2 }
                    Add.run(opts, cwd, out, err)
                }
                "clean" -> Clean.run(cwd, p!!.has("--all"), out, err, env)
                "api-dump", "api-check" -> ApiDump.run(command.name, cwd, p!!.last("--dir"), p.last(if (command.name == "api-dump") "--out" else "--api"), p.has("--strict"), out, err, env)
                "export" -> Export.run(cwd, p!!.last("--out") ?: throw UsageError("gokt export needs --out <dir>"), p.has("--no-line"), p.has("--check"), bindTransitive(p), out, err, env)
                "bind" -> bind(p!!, cwd, out, err, env)
                else -> buildCommand(command.name, p!!, cwd, out, err, programOut, env)
            }
        } catch (e: UsageError) {
            err.println("gokt: ${e.message}")
            err.println("usage: gokt ${command.name} ${command.synopsis}  (gokt ${command.name} --help)")
            return 2
        } catch (e: ProjectException) {
            err.println("gokt: ${e.message}")
            return 1
        }
    }

    private fun bind(p: Parsed, cwd: Path, out: PrintStream, err: PrintStream, env: Map<String, String>): Int {
        val transitive = bindTransitive(p)
        val sources = p.all("--sources")
        val dir = if (sources.isEmpty()) Gokt.stubs(cwd, err, bindTransitive = transitive, env = env, tags = tags(p)) else {
            val work = p.last("--work") ?: throw UsageError("gokt bind --sources needs --work <dir>")
            Gokt.stubs(sources.map { cwd.resolve(it).toAbsolutePath() }, cwd.resolve(work).toAbsolutePath(), err, bindTransitive = transitive, env = env)
        } ?: return 1
        out.println(dir)
        return 0
    }

    private fun buildCommand(name: String, p: Parsed, cwd: Path, out: PrintStream, err: PrintStream, programOut: OutputStream?, env: Map<String, String>): Int {
        val transitive = bindTransitive(p)
        val debug = name == "debug" || p.has("--debug")
        val outcome = Gokt.build(cwd, err, debug = debug, noCache = p.has("--no-cache"), bindTransitive = transitive, env = env, tests = name == "test" || p.has("--tests"), exportCheck = p.has("--export-check"), tags = tags(p))
        if (outcome.exitCode != 0) return outcome.exitCode
        val layout = outcome.layout!!
        return when (name) {
            "run" -> Gokt.run(layout, p.program, err, programOut, tags(p), env)
            "test" -> Gokt.test(layout, p.program, err, programOut, tags(p), env)
            "debug" -> debugCommand(layout, p.all("--listen"), p.all("--break"), p.program, out, err, goTags(layout, tags(p), env))
            else -> {
                if (debug) {
                    if (!layout.isProgram) { out.println("gokt: a library has no binary; the generated Go carries absolute //line paths"); return 0 }
                    out.println(Debugger.compile(layout, err, goTags(layout, tags(p), env)) ?: return 1)
                }
                0
            }
        }
    }

    private fun goTags(layout: ProjectLayout, flag: List<String>?, env: Map<String, String>): List<String> = Gokt.resolveTags(flag, layout.config) { env[it] }

    /** `gokt debug` (S8-08): the debug-path build is done; compile with `-N -l`, start headless Delve, print how to attach, stay until it ends. Returns the exit code. */
    private fun debugCommand(layout: ProjectLayout, listens: List<String>, breaks: List<String>, args: List<String>, out: PrintStream, err: PrintStream, tags: List<String>): Int {
        val bin = Debugger.compile(layout, err, tags) ?: return 1
        val session = Debugger.start(layout, bin, DebugOptions(listens.lastOrNull() ?: DebugOptions().listen, breaks, args), out, err) ?: return 1
        err.println(Debugger.attachInstructions(session))
        return session.awaitExit()
    }
}
