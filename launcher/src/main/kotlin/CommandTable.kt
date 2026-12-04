/** One option of a command: `--name`, or `--name <value>` when [value] names the argument. A copy of cli/.../CommandTable.kt (a test compares the two). */
class Flag(val name: String, val value: String?, val help: String)

class Command(
    val name: String,
    val aliases: List<String>,
    val synopsis: String,
    val summary: String,
    val flags: List<Flag>,
    val passthrough: Boolean = false,
    val positional: Boolean = false,
    val exit: String? = null,
    /** True for the commands that only the native front end has (`doctor`, `setup`): they are not in the table of the JVM CLI. */
    val native: Boolean = false,
)

object CommandTable {
    val noCache = Flag("--no-cache", null, "build even when no input changed since the last build (the digest in build/gokt/last-build)")
    val bindTransitive = Flag("--bind-transitive", "<0|1>", "bind the packages that the API of the imported ones names (default 1; precedence: this flag, the environment variable GOKT_BIND_TRANSITIVE, bind.transitive in gokt.yaml)")

    val jvmCommands: List<Command> = listOf(
        Command(
            "init", emptyList(), "[dir]", "create a project: go.mod, Gradle build, a hello world",
            listOf(
                Flag("--module", "<go module path>", "the Go module path (default example.com/<directory name>)"),
                Flag("--name", "<app>", "the project name (default: the directory name)"),
                Flag("--force", null, "write into a directory that is not empty (overwrites the files it writes)"),
                Flag("--local-rt", "<gokotlin checkout>/rt", "depend on a gokotlin checkout instead of the published artifacts (development)"),
                Flag("--gokt-version", "<vX.Y.Z>", "the gokotlin release the project uses (default: the version of this gokt)"),
                Flag("--maven-local", null, "also resolve from mavenLocal() (release dry run)"),
            ),
            positional = true,
        ),
        Command(
            "build", emptyList(), "[options]", "compile src/main/kotlin to Go below gen/; does nothing when no input changed",
            listOf(
                Flag("--debug", null, "write absolute //line paths (machine specific, for Delve and IDEs; never cached by Gradle)"),
                Flag("--tests", null, "also compile the Kotlin tests (src/test/kotlin, test in gokt.yaml) to _test.go files, as gokt test does"),
                Flag("--export-check", null, "build as a library whose exported Go names are a promise: an exported overload (Show_Int, Show_String) or an exported name that got a number (Counter_2) is an error, fix with @GoName (the checks of gokt export and api-check)"),
                noCache, bindTransitive,
            ),
        ),
        Command(
            "run", emptyList(), "[options] [-- args...]", "build, then go run the program",
            listOf(noCache, bindTransitive), passthrough = true, exit = "the exit code of the program (1 when there is nothing to run, 127 when go is missing)",
        ),
        Command(
            "test", emptyList(), "[options] [-- go test flags...]", "build with the Kotlin tests (src/test/kotlin), then go test ./...",
            listOf(noCache, bindTransitive), passthrough = true,
            exit = "the exit code of go test (1 also when the project does not compile, 127 when go is missing)",
        ),
        Command(
            "debug", emptyList(), "[options] [-- args...]", "build with absolute //line paths and start headless Delve",
            listOf(
                Flag("--listen", "<host:port>", "the Delve API address (default 127.0.0.1:2345)"),
                Flag("--break", "<File.kt:line>", "a breakpoint, repeatable"),
                noCache, bindTransitive,
            ),
            passthrough = true, exit = "the exit code of the debugged program",
        ),
        Command(
            "bind", listOf("stubs"), "[options]", "write the Go binding stubs to build/gokt/bindings without compiling (what the IDE reads); prints the directory",
            listOf(
                Flag("--sources", "<dir>", "loose sources instead of a project (the repository's golden cases), repeatable; needs --work"),
                Flag("--work", "<dir>", "the work directory of --sources: the offline module, the cache, the stubs"),
                bindTransitive,
            ),
        ),
        Command(
            "clean", emptyList(), "[--all]", "remove gen/ and build/gokt; keeps the gokt-bind binary and the binding cache (sources and go.mod are never touched)",
            listOf(Flag("--all", null, "also remove the gokt-bind binary and the binding cache")),
        ),
    )

    /** The commands only this front end has. */
    val nativeCommands: List<Command> = listOf(
        Command(
            "doctor", emptyList(), "", "check the toolchain: Go, Delve, JDK 25, the cached compiler of the project's version, the network",
            emptyList(), exit = "0 when Go is usable, 1 when it is missing or too old", native = true,
        ),
        Command(
            "setup", emptyList(), "[--version <vX.Y.Z>]", "download the JDK and the compiler jars of the project's gokotlin version now (what the first build does anyway)",
            listOf(Flag("--version", "<vX.Y.Z>", "the gokotlin release (default: the plugin version in build.gradle.kts, outside a project the version of this gokt)")),
            native = true,
        ),
    )

    val commands: List<Command> = concat(jvmCommands, nativeCommands)

    val globalFlags: List<Flag> = listOf(
        Flag("--help", null, "print this text (also `gokt <command> --help`) and exit 0"),
        Flag("--version", null, "print the gokt version and the Kotlin version it embeds, and exit 0"),
    )

    val exitCodes: List<Pair<Int, String>> = listOf(
        0 to "ok (also: a build that was skipped because no input changed)",
        1 to "the project or the program is wrong: no go.mod, no sources, compile errors, a Go package that cannot be bound",
        2 to "usage error (unknown command or option, a missing value) or an internal error of the compiler",
    )

    fun find(name: String): Command? = commands.firstOrNull { name == it.name || name in it.aliases }

    private fun flagText(f: Flag) = if (f.value == null) f.name else "${f.name} ${f.value}"

    private fun commandLine(c: Command) = "gokt ${c.name}" + if (c.synopsis.isEmpty()) "" else " ${c.synopsis}"

    /** The usage text of [list]: one line per command, the global options and the exit codes (the text of the JVM CLI when [list] is its table). */
    fun usage(list: List<Command> = commands): String = buildString {
        appendLine("usage: gokt <command> [options]")
        appendLine()
        appendLine("commands:")
        val width = list.maxOf { commandLine(it).length }
        for (c in list) appendLine("  ${commandLine(c).padEnd(width)}  ${c.summary}")
        appendLine()
        appendLine("options of every command: ${globalFlags.joinToString(", ") { it.name }}; `gokt <command> --help` lists the options of a command")
        appendLine()
        appendLine("exit codes:")
        for ((code, text) in exitCodes) appendLine("  $code  $text")
    }

    /** The help of one command: synopsis, summary, options, exit code. */
    fun help(c: Command): String = buildString {
        appendLine("usage: ${commandLine(c)}")
        if (c.aliases.isNotEmpty()) appendLine("alias: ${c.aliases.joinToString { "gokt $it" }}")
        appendLine()
        appendLine(c.summary)
        appendLine()
        appendLine("options:")
        val all = concat(c.flags, globalFlags.take(1))
        val width = all.maxOf { flagText(it).length }
        for (f in all) appendLine("  ${flagText(f).padEnd(width)}  ${f.help}")
        if (c.passthrough) appendLine("  ${"--".padEnd(width)}  the arguments after -- go to the program")
        appendLine()
        appendLine("exit code: " + (c.exit ?: "0 ok, 1 project or compile error, 2 usage or internal error"))
    }
}

/** `a + b` for lists: the stdlib of this dialect has `plus(element)` only (Q-launcher-1: list + list is a List<Any>). */
fun <T> concat(a: List<T>, b: List<T>): List<T> {
    val r = mutableListOf<T>()
    r.addAll(a)
    r.addAll(b)
    return r
}
