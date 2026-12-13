// P-262: only `a to b` written in the map literal is read as an entry; a Pair value (a variable, a function result) keeps the diagnostic, also next to an inline entry
@Suppress("NOTHING_TO_INLINE")
inline fun q(s: String): String {
    val t = s.trim()
    return t + "!"
}

fun pair(): Pair<String, String> = "b" to "y"

fun main() {
    val p = "a" to "x"
    println(mapOf(p, "c" to "z").size)
    println(mutableMapOf("c" to "z", pair()).size)
    println(mapOf(p, "env" to q(" e ")).size)
}
