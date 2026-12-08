import go.fmt.fprintln
import go.os.exit
import go.os.getenv
import go.os.setenv
import go.os.stderr
import gokotlin.tui.Tui
import gokotlin.tui.TuiException
import gokotlin.tui.UiFlags

/** An error that ends `gokt` with a message and an exit code (1: the project or the machine is wrong, 2: usage). */
class GoktException(message: String, val exitCode: Int = 1) : Exception(message)

/** Prints [line] on stderr. */
fun eprintln(line: String) {
    fprintln(stderr, line)
}

/** Prints `gokt: <message>` on stderr. */
fun note(message: String) {
    fprintln(stderr, "gokt: $message")
}

/** `GOKT_VERBOSE=1` (shared with the JVM compiler, P-87): the per-file lines of the toolchain download (P-88). The phase and summary lines are always shown. */
fun verboseOutput(): Boolean = getenv("GOKT_VERBOSE") == "1"

/** A byte count for a message: `190 MB`. */
fun megabytes(bytes: Long): String = "${(bytes + 500000) / 1000000} MB"

/**
 * The native `gokt` (P-51, ADR-0033): `init`, `clean`, `doctor`, `setup`, `--version` and `--help` run here, every other command goes to the JVM compiler
 * (`java -cp <jars> gokotlin.cli.MainKt`) with the arguments, the stdio and the exit code unchanged. Written in gokotlin, compiled by the JVM compiler at release time.
 */
fun main(args: Array<String>) {
    exit(run(args.toList()))
}

/** The switches before the command (`gokt --plain --yes build`): they belong to the front end, the command and its arguments reach the JVM compiler unchanged. */
class GlobalFlags(val noDownload: Boolean, val ui: UiFlags, val rest: List<String>, val verbose: Boolean = false)

/**
 * Takes `--no-download`, `--plain`, `--yes` / `-y`, `--accessible` and `--verbose` off the front of [argv], in any order. `--verbose` (P-132, Q423) is also taken from
 * anywhere before a `--` (`gokt build --verbose`): it is `GOKT_VERBOSE=1`, which the JVM compiler reads, so it is not passed on.
 */
fun parseGlobalFlags(argv: List<String>): GlobalFlags {
    var noDownload = false
    var plain = false
    var yes = false
    var accessible = false
    var verbose = false
    var i = 0
    while (i < argv.size) {
        val a = argv[i]
        if (a == "--no-download") noDownload = true
        else if (a == "--plain") plain = true
        else if (a == "--yes" || a == "-y") yes = true
        else if (a == "--accessible") accessible = true
        else if (a == "--verbose") verbose = true
        else break
        i++
    }
    val tail = argv.drop(i)
    val dashes = tail.indexOf("--")
    val options = if (dashes >= 0) tail.take(dashes) else tail
    if ("--verbose" in options) verbose = true
    val rest = options.filter { it != "--verbose" } + (if (dashes >= 0) tail.drop(dashes) else emptyList())
    return GlobalFlags(noDownload, UiFlags(plain, yes, accessible), rest, verbose)
}

fun run(argv: List<String>): Int {
    try {
        val flags = parseGlobalFlags(argv)
        if (flags.verbose) setenv("GOKT_VERBOSE", "1")
        // the interface draws on stderr: stdout carries the output of the commands (P-102a, ADR-0040)
        return Launcher(Settings.fromEnvironment(flags.noDownload), Tui.process(flags.ui, stderr)).execute(flags.rest)
    } catch (e: GoktException) {
        note(e.message ?: "failed")
        return e.exitCode
    } catch (e: TuiException) {
        // Ctrl+C in a prompt: no stack trace, the exit code of an interrupt
        note(e.message ?: "cancelled")
        return 130
    }
}
