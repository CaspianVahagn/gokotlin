import go.fmt.fprintln
import go.os.exit
import go.os.stderr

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

/**
 * The native `gokt` (P-51, ADR-0033): `init`, `clean`, `doctor`, `setup`, `--version` and `--help` run here, every other command goes to the JVM compiler
 * (`java -cp <jars> gokotlin.cli.MainKt`) with the arguments, the stdio and the exit code unchanged. Written in gokotlin, compiled by the JVM compiler at release time.
 */
fun main(args: Array<String>) {
    exit(run(args.toList()))
}

fun run(argv: List<String>): Int {
    try {
        // --no-download is the one option of the front end itself: it comes before the command, so the command's arguments reach the JVM compiler unchanged
        val noDownload = argv.firstOrNull() == "--no-download"
        return Launcher(Settings.fromEnvironment(noDownload)).execute(if (noDownload) argv.drop(1) else argv)
    } catch (e: GoktException) {
        note(e.message ?: "failed")
        return e.exitCode
    }
}
