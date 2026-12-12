// P-256 (Q613): a branch that calls a function returning `Nothing` ends the path; where the branches end a function, Go needs `panic(rt.Unreachable())` after the call
class ConfigException(message: String) : Exception(message)

fun fail(message: String): Nothing = throw ConfigException(message)

// the shape of the finding: the `else` of a `when` expression body
fun bool(v: String): Boolean = when (v) {
    "true" -> true
    "false" -> false
    else -> fail("not a boolean: $v")
}

// `error()` and `TODO()` are panics already
fun kind(code: Int): String = when (code) {
    1 -> "one"
    2 -> "two"
    else -> error("bad code $code")
}

fun later(x: Int): String = when {
    x > 0 -> "positive"
    else -> TODO("negative $x")
}

// the `Nothing` call in a branch that is not the last one
fun level(name: String): Int = when (name) {
    "debug" -> 0
    "fatal" -> fail("fatal is not a level")
    "info" -> 1
    else -> 2
}

// nested `when`, a block branch, the other `if` / elvis / `try` positions
fun port(scheme: String, text: String?): Int = when (scheme) {
    "http" -> if (text == null) 80 else text.toIntOrNull() ?: fail("bad port $text")
    "https" -> {
        val p = text?.toIntOrNull() ?: 443
        if (p > 0) p else fail("negative port $p")
    }
    else -> when {
        scheme.isEmpty() -> fail("no scheme")
        else -> fail("unknown scheme $scheme")
    }
}

fun sign(x: Int): Int = if (x >= 0) 1 else fail("negative")

fun parsed(text: String): Int = try { text.toInt() } catch (e: NumberFormatException) { fail("not a number: $text") }

// a `return when` in a block body, a member, and a sealed type (type switch)
sealed interface Setting
class Flag(val on: Boolean) : Setting
class Count(val n: Int) : Setting
class Unknown(val raw: String) : Setting

class Config(private val values: Map<String, String>) {
    fun require(key: String): String {
        val v = values[key]
        return when {
            v != null -> v
            else -> fail("missing $key")
        }
    }
}

fun weight(s: Setting): Int = when (s) {
    is Flag -> if (s.on) 1 else 0
    is Count -> s.n
    is Unknown -> fail("unknown setting ${s.raw}")
}

fun main() {
    println(bool("true"))
    try { bool("yes") } catch (e: ConfigException) { println(e.message) }
    println(kind(2))
    try { kind(3) } catch (e: IllegalStateException) { println(e.message) }
    println(later(1))
    try { later(-1) } catch (e: NotImplementedError) { println(e.message) }
    println(level("info"))
    try { level("fatal") } catch (e: ConfigException) { println(e.message) }
    println(port("http", null))
    println(port("http", "8080"))
    try { port("http", "x") } catch (e: ConfigException) { println(e.message) }
    println(port("https", null))
    try { port("https", "-1") } catch (e: ConfigException) { println(e.message) }
    try { port("", null) } catch (e: ConfigException) { println(e.message) }
    try { port("ftp", null) } catch (e: ConfigException) { println(e.message) }
    println(sign(4))
    try { sign(-4) } catch (e: ConfigException) { println(e.message) }
    println(parsed("12"))
    try { parsed("z") } catch (e: ConfigException) { println(e.message) }
    val config = Config(mapOf("host" to "localhost"))
    println(config.require("host"))
    try { config.require("user") } catch (e: ConfigException) { println(e.message) }
    val check: (Int) -> String = { n -> when (n % 2) { 0 -> "even"; else -> fail("odd $n") } }
    println(check(4))
    try { check(3) } catch (e: ConfigException) { println(e.message) }
    println(weight(Flag(true)) + weight(Count(5)))
    try { weight(Unknown("color")) } catch (e: ConfigException) { println(e.message) }
}
