import go.context.background
import go.runtime.GOOS
import gokotlin.concurrent.withCancel
import gokotlin.exec.*

// P-282: gokotlin.exec core. `go` and `sh` exist on every dev machine; nothing here touches the network or prints a path.
fun goVersion(): Boolean = command("go", "version") {}.outputText().startsWith("go version")

fun goos(): String = command("go", "env", "GOOS") {}.outputText().trimEnd()

fun cat(text: String): String = command("cat") { stdinText(text) }.outputText()

fun both(): String = command("sh", "-c", "echo out; echo err >&2") {}.combinedText()

fun readEnv(): String =
    command("sh", "-c", "echo \$GOKT_EXEC_K") { inheritEnv("GOKT_EXEC_K=v1") }.outputText().trimEnd()

fun exitThree(): Int = command("sh", "-c", "exit 3") {}.runExitCode()

fun inWorkDir(): Boolean = command("pwd") { dir = "/" }.outputText() == "/\n"

fun failing(): String {
    try {
        command("sh", "-c", "echo oops >&2; exit 3") {}.outputText()
        return "no error"
    } catch (e: GoError) {
        return "code=${e.exitCode} stderr=${e.stderrText.trimEnd()}"
    }
}

fun notFound(): Boolean {
    try {
        command("gokt-no-such-program-xyz") {}.runExitCode()
        return false
    } catch (e: GoError) {
        return e.exitCode == null
    }
}

fun cancelled(): Boolean {
    val (ctx, cancel) = background().withCancel()
    cancel()
    try {
        command(ctx, "sleep", "5") {}.runExitCode()
        return false
    } catch (e: GoError) {
        return e.exitCode == null
    }
}

fun main() {
    println(goVersion())
    println(goos() == GOOS)
    println(cat("hello"))
    print(both().lines().sorted().joinToString("|"))
    println()
    println(readEnv())
    println(exitThree())
    println(inWorkDir())
    println(failing())
    println(notFound())
    println(cancelled())
}
