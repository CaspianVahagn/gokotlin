import go.log.slog.Attr
import go.log.slog.LevelDebug
import go.log.slog.LevelInfo
import go.log.slog.LevelWarn
import go.log.slog.LogValuer
import go.log.slog.Value
import go.log.slog.info
import go.log.slog.debug
import go.log.slog.with
import go.log.slog.stringValue
import go.context.background
import go.os.stdout
import go.time.Time
import gokotlin.concurrent.seconds
import gokotlin.slog.*

// P-283: gokotlin.slog. The time key is dropped by ReplaceAttr, so the output is the same on every run.
class Secret(val v: String) : LogValuer {
    override fun logValue(): Value = stringValue("***")
}

fun json() = jsonLogger(stdout) {
    level = LevelDebug
    replaceAttr = { _, a -> if (a.key == "time") Attr() else a }
}

fun text() = textLogger(stdout) {
    replaceAttr = { _, a -> if (a.key == "time") Attr() else a }
}

fun main() {
    val j = json().with("service", "sentinel")
    j.info("typed", attr("s", "str"), attr("i", 1), attr("l", 2L), attr("b", true), attr("f", 1.5), attr("d", 3.seconds))
    j.info("any", attr("secret", Secret("x")), attr("nil", null))
    j.info("key-value", "repo", "r", "run", 7)

    val t = text()
    t.info("text", attr("s", "a b"), "k", "v")
    t.debug("hidden")
    t.ifEnabled(LevelDebug) { info("not printed") }
    t.ifEnabled(LevelWarn) { info("warn enabled") }
    t.ifEnabled(LevelInfo) { info("guarded", attr("n", 1)) }
    t.ifEnabled(background(), LevelInfo) { info("guarded ctx") }
    j.ifEnabled(LevelDebug) { debug("debug on", attr("at", Time())) }

}
