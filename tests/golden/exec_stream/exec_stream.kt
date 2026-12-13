import go.context.background
import gokotlin.concurrent.milliseconds
import gokotlin.concurrent.withCancel
import gokotlin.exec.*

// P-286: forEachOutputLine and terminateGracefully. POSIX `sh` only; the lines of the helper are the synchronisation, no sleep decides an outcome.
fun lines(script: String): List<String> {
    val out = mutableListOf<String>()
    command("sh", "-c", script) {}.forEachOutputLine { out.add(it) }
    return out
}

// the lines arrive first, then the exit status is thrown
fun failing(): String {
    val out = mutableListOf<String>()
    try {
        command("sh", "-c", "printf 'x\\ny\\n'; exit 4") {}.forEachOutputLine { out.add(it) }
        return "no error"
    } catch (e: GoError) {
        return "$out code=${e.exitCode}"
    }
}

// the callback throws on the first line: the process (it would run for 5 s) is killed and waited for, then the exception goes on
fun throwing(): String {
    val cmd = command("sh", "-c", "echo one; echo two; sleep 5") {}
    try {
        cmd.forEachOutputLine { if (it == "one") throw IllegalStateException("stop at $it") }
        return "no error"
    } catch (e: IllegalStateException) {
        return "${e.message} waited=${cmd.processState != null} exited=${cmd.processState!!.exited()}"
    }
}

// SIGTERM is handled: "term" is the last line, the process exits with 0, and Wait still reports the context error (Go: Cancel ran)
fun graceful(): String {
    val (ctx, cancel) = background().withCancel()
    val out = mutableListOf<String>()
    val cmd = command(ctx, "sh", "-c", "trap 'echo term; exit 0' TERM; echo ready; while :; do sleep 0.05; done") { terminateGracefully(1000.milliseconds) }
    try {
        cmd.forEachOutputLine {
            out.add(it)
            if (it == "ready") cancel()
        }
        return "no error"
    } catch (e: GoError) {
        return "$out ${e.message} code=${cmd.processState!!.exitCode()}"
    }
}

// SIGTERM is ignored: after the grace period the process is killed
fun stubborn(): String {
    val (ctx, cancel) = background().withCancel()
    val out = mutableListOf<String>()
    val cmd = command(ctx, "sh", "-c", "trap '' TERM; echo ready; while :; do sleep 0.05; done") { terminateGracefully(200.milliseconds) }
    try {
        cmd.forEachOutputLine {
            out.add(it)
            if (it == "ready") cancel()
        }
        return "no error"
    } catch (e: GoError) {
        return "$out code=${e.exitCode} ${e.message}"
    }
}

fun main() {
    println(lines("printf 'a\\nb\\nc\\n'"))
    println(lines("printf 'no newline at the end'"))
    println(failing())
    println(throwing())
    println(graceful())
    println(stubborn())
}
