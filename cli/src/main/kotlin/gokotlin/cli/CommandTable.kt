package gokotlin.cli

/** One option of a command: `--name`, or `--name <value>` / `--name=<value>` when [value] names the argument. */
class Flag(val name: String, val value: String?, val help: String)

/**
 * One command of `gokt`. A plain list of data (no behaviour): `--help`, the usage text and the documentation are generated from [CommandTable], and the native front
 * end of P-51 reuses the same table.
 */
class Command(
    val name: String,
    /** Other names of the command (`stubs` for `bind`). */
    val aliases: List<String>,
    /** The arguments after the command name, for the synopsis. */
    val synopsis: String,
    val summary: String,
    val flags: List<Flag>,
    /** Whether the arguments after `--` go to the program (`run`, `debug`). */
    val passthrough: Boolean = false,
    /** Whether one positional argument is allowed (`init [dir]`). */
    val positional: Boolean = false,
    /** What the exit code of this command is, when it differs from [CommandTable.exitCodes]. */
    val exit: String? = null,
)

object CommandTable {
    val noCache = Flag("--no-cache", null, "build even when no input changed since the last build (the digest in build/gokt/last-build), and compile the libraries without reading the library cache")
    val bindTransitive = Flag("--bind-transitive", "<0|1>", "bind the packages that the API of the imported ones names (default 1; precedence: this flag, the environment variable GOKT_BIND_TRANSITIVE, bind.transitive in gokt.yaml)")
    val prod = Flag("--prod", null, "the release build (ADR-0057): the program compiled as a closed world, a call of a type with one implementation is a direct call (prod.devirtualize in gokt.yaml, default true), and the project's PGO profile (prod.pgo in gokt.yaml) copied to gen/cmd/<app>/default.pgo, so that go build uses it; a build without --prod removes it again. Not with --export-check")
    val pgo = Flag("--pgo", "<file|off>", "the PGO profile of this build, copied to gen/cmd/<app>/default.pgo (every main package of the project; relative to the working directory), also without --prod; off: none, not even prod.pgo")
    val tags = Flag("--tags", "<a,b>", "Go build tags: the Go packages are bound with them (go list -tags) and go run / go test get -tags; gen/ does not depend on them (default none; precedence: this flag, the environment variable GOKT_TAGS, build.tags in gokt.yaml)")

    val commands: List<Command> = listOf(
        Command(
            "init", emptyList(), "[dir]", "create a project: go.mod, Gradle build, a hello world",
            listOf(
                Flag("--module", "<go module path>", "the Go module path (default example.com/<directory name>)"),
                Flag("--name", "<app>", "the project name (default: the directory name)"),
                Flag("--force", null, "write into a directory that is not empty (overwrites the files it writes)"),
                Flag("--local-rt", "<gokotlin checkout>/rt", "depend on a gokotlin checkout instead of the published artifacts (development)"),
                Flag("--gokt-version", "<X.Y.Z>", "the gokotlin release the project uses (default: the version of this gokt)"),
                Flag("--maven-local", null, "also resolve from mavenLocal() (release dry run)"),
                Flag("--workspace", null, "create the root of a Gradle build for several gokotlin projects instead (no go.mod, no sources; gokt add adds them); --module is the prefix of their module paths"),
            ),
            positional = true,
        ),
        Command(
            "add", emptyList(), "app|lib <name> | dep <project> <lib>...", "add a gokotlin project to the Gradle build (directory, settings.gradle.kts, go.work), or a dependency of an app on a library of the build",
            listOf(
                Flag("--uses", "<lib,lib>", "the libraries of the build that the new app depends on (dependencies: in its gokt.yaml); . is the root project"),
                Flag("--module", "<go module path>", "the Go module path of the new project (default <prefix>/<name>: the module of the root project, else gokt.modulePrefix of gradle.properties)"),
                Flag("--move-root", "<dir>", "first move the root project into <dir>/ (sources, go.mod, gokt.yaml, gen/, build/; paths, .run/ tasks and the build script rewritten), so that the root becomes a workspace"),
            ),
            positional = true,
            exit = "0 ok (also: a dependency that is listed already), 1 the project exists or a file cannot be edited safely (then nothing is written), 2 usage error",
        ),
        Command(
            "build", emptyList(), "[options]", "compile src/main/kotlin to Go below gen/; does nothing when no input changed",
            listOf(
                Flag("--debug", null, "write absolute //line paths (machine specific, for Delve and IDEs; never cached by Gradle)"),
                Flag("--tests", null, "also compile the Kotlin tests (src/test/kotlin, test in gokt.yaml) to _test.go files and the fixtures (src/testFixtures/kotlin), as gokt test does"),
                Flag("--export-check", null, "build as a library whose exported Go names are a promise: an exported overload (Show_Int, Show_String) or an exported name that got a number (Counter_2) is an error, fix with @GoName (the checks of gokt export and api-check)"),
                prod, pgo, noCache, bindTransitive, tags,
            ),
        ),
        Command(
            "run", emptyList(), "[options] [-- args...]", "build, then go run the program",
            listOf(prod, pgo, noCache, bindTransitive, tags), passthrough = true, exit = "the exit code of the program (1 when there is nothing to run, 127 when go is missing)",
        ),
        Command(
            "test", emptyList(), "[options] [-- go test flags...]", "build with the Kotlin tests (src/test/kotlin) and fixtures (src/testFixtures/kotlin), then go test ./...",
            listOf(prod, pgo, noCache, bindTransitive, tags), passthrough = true,
            exit = "the exit code of go test (1 also when the project does not compile, 127 when go is missing)",
        ),
        Command(
            "debug", emptyList(), "[options] [-- args...]", "build with absolute //line paths and start headless Delve",
            listOf(
                Flag("--listen", "<host:port>", "the Delve API address (default 127.0.0.1:2345)"),
                Flag("--break", "<File.kt:line>", "a breakpoint, repeatable"),
                noCache, bindTransitive, tags,
            ),
            passthrough = true, exit = "the exit code of the debugged program",
        ),
        Command(
            "bind", listOf("stubs"), "[options]", "write the Go binding stubs to build/gokt/bindings without compiling (what the IDE reads); prints the directory",
            listOf(
                Flag("--out", "<dir>", "write to this directory outside the project and nothing into the project: bindings/ (the stubs), stdlib/ (the stdlib sources), dependencies.txt and sources.txt (the source directories of the dependencies and of the project), copies of go.mod and go.sum, the cache"),
                Flag("--sources", "<dir>", "loose sources instead of a project (the repository's golden cases), repeatable; needs --work"),
                Flag("--work", "<dir>", "the work directory of --sources: the offline module, the cache, the stubs"),
                bindTransitive, tags,
            ),
        ),
        Command(
            "export", emptyList(), "--out <dir> [options]", "write the library as a self-contained Go module (go.mod, packages without gen/, api.txt) that Go developers go get without a JDK",
            listOf(
                Flag("--out", "<dir>", "the directory of the module tree (created; only files an export generated are replaced or removed there)"),
                Flag("--no-line", null, "write no //line comments: a panic shows Go files and lines of the tree (default: .kt files and lines)"),
                Flag("--check", null, "write nothing; fail when --out is not what an export writes now (the gate \"the committed Go is up to date\")"),
                bindTransitive,
            ),
            exit = "0 ok, 1 the project does not build, the tree cannot be written, or (--check) the tree is stale",
        ),
        Command(
            "api-dump", emptyList(), "[options]", "write the exported Go surface of the library (gen/, built with --export-check first) to api.txt",
            listOf(
                Flag("--out", "<file>", "the file to write (default api.txt in the project root)"),
                Flag("--dir", "<dir>", "describe this directory of Go packages as it is (a distributed module: no Kotlin sources, no build) instead of building the project"),
            ),
            exit = "0 ok, 1 the project does not build or the Go packages do not load",
        ),
        Command(
            "api-check", emptyList(), "[options]", "compare the exported Go surface with the committed api.txt: fail when something is gone or changed, with --strict also when something is new (prints - and + lines)",
            listOf(
                Flag("--api", "<file>", "the committed file (default api.txt in the project root)"),
                Flag("--dir", "<dir>", "check this directory of Go packages as it is (a distributed module: no Kotlin sources, no build) instead of building the project"),
                Flag("--strict", null, "an addition is a failure too (default: only a removal or a change fails)"),
            ),
            exit = "0 the surface matches (or only grew), 1 it differs (or --strict and it grew), or the project does not build",
        ),
        Command(
            "clean", emptyList(), "[--all]", "remove gen/ and build/gokt; keeps the gokt-bind binary and the binding cache (sources and go.mod are never touched)",
            listOf(Flag("--all", null, "also remove the gokt-bind binary and the binding cache")),
        ),
    )

    /** `--help`, `-h` and `--version` are understood everywhere and are not listed per command. */
    val globalFlags: List<Flag> = listOf(
        Flag("--help", null, "print this text (also `gokt <command> --help`) and exit 0"),
        Flag("--version", null, "print the gokt version and the Kotlin version it embeds, and exit 0"),
        Flag("--verbose", null, "show the diagnostic lines a normal run keeps quiet: the bind cache hit and miss lines, the download URLs; the same as GOKT_VERBOSE=1"),
    )

    /** The exit codes of `gokt`. */
    val exitCodes: List<Pair<Int, String>> = listOf(
        0 to "ok (also: a build that was skipped because no input changed)",
        1 to "the project or the program is wrong: no go.mod, no sources, compile errors, a Go package that cannot be bound",
        2 to "usage error (unknown command or option, a missing value) or an internal error of the compiler",
    )

    fun find(name: String): Command? = commands.firstOrNull { name == it.name || name in it.aliases }

    private fun flagText(f: Flag) = if (f.value == null) f.name else "${f.name} ${f.value}"

    private fun commandLine(c: Command) = "gokt ${c.name}" + if (c.synopsis.isEmpty()) "" else " ${c.synopsis}"

    /** The usage text: one line per command, the global options and the exit codes. */
    fun usage(): String = buildString {
        appendLine("usage: gokt <command> [options]")
        appendLine()
        appendLine("commands:")
        val width = commands.maxOf { commandLine(it).length }
        for (c in commands) appendLine("  ${commandLine(c).padEnd(width)}  ${c.summary}")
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
        val all = c.flags + globalFlags.filter { it.name != "--version" }
        val width = all.maxOf { flagText(it).length }
        for (f in all) appendLine("  ${flagText(f).padEnd(width)}  ${f.help}")
        if (c.passthrough) appendLine("  ${"--".padEnd(width)}  the arguments after -- go to the program")
        appendLine()
        appendLine("exit code: " + (c.exit ?: "0 ok, 1 project or compile error, 2 usage or internal error"))
    }
}
