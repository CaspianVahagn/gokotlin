import go.context.background
import go.fmt.println as fmtPrintln
import go.log.slog.Attr
import go.log.slog.LevelInfo
import go.log.slog.Logger
import go.log.slog.group
import go.log.slog.info as slogInfo
import go.log.slog.setDefault
import go.log.slog.with as slogWith
import go.os.stdout
import gokotlin.slog.*

// P-293: a Kotlin Pair where a slog key-value function expects a key is a warning (.warn): slog logs it as !BADKEY (.out) and go vet fails (.vet), but the build goes on.
fun text() = textLogger(stdout) {
    replaceAttr = { _, a -> if (a.key == "time") Attr() else a }
}

// the warning is here, at the spread of Pairs, not at the calls of kv
fun kv(log: Logger, msg: String, vararg pairs: Pair<String, Any?>) = log.info(msg, *pairs)

fun show(vararg xs: Any?) {
    for (x in xs) println(x)
}

fun main() {
    val log = text()
    log.info("pair", "k" to 1)
    log.with("service" to "api").info("with")
    log.log(background(), LevelInfo, "after attr", attr("a", 1), "k" to 2)
    log.info("after key-value", "a", 1, "k" to 2, "j" to 3)
    log.info("literal spread", *arrayOf("a", 1, "k" to 2))
    log.info("group", group("g", "k" to 1))
    kv(log, "spread", "k" to 1)
    setDefault(log)
    slogInfo("package", "user" to "ann")
    slogWith("package" to "with").info("package with")

    // no warning: Go's key-value form, attr, a Pair as the value of a key, a Pair after a value of unknown kind, fmt, a user vararg, a Pair inside a list
    log.info("key-value", "k", 1)
    log.info("attr", attr("k", 1))
    log.info("pair as value", "p", "k" to 1)
    val key: Any = "p"
    log.info("unknown position", key, "k" to 1)
    fmtPrintln("k" to 1)
    show("k" to 1)
    log.info("list", "pairs", listOf("k" to 1))
}
