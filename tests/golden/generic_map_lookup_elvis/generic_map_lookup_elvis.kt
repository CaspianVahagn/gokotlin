// P-140: a nullable map lookup with a type-parameter value type.
fun <K, V> need(m: Map<K, V>, k: K): V = m[k] ?: throw IllegalStateException("missing")

fun <K, V> orDefault(m: Map<K, V>, k: K, d: V): V = m[k] ?: d

fun main() {
    val m = mapOf("a" to 1, "b" to 2)
    println(need(m, "a"))
    println(orDefault(m, "z", 9))
    try {
        need(m, "q")
    } catch (e: IllegalStateException) {
        println(e.message)
    }
}
