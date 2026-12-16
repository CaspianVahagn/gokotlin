// P-353 (Q826): a constant whose Kotlin type is Comparable<*> (Go's any) keeps its Go type, as it does for Any
fun main() {
    // the element type is inferred as Comparable<*>?
    val v = listOf(4L, 5.5f, 7u, null)
    println(v)
    println(v[0] is Long)
    println(v[1] is Float)
    println(v[2] is Int)
    println(v[2] is UInt)
    println(v[3] == null)
    // a mixed map: the value type is inferred as a Comparable intersection
    val m = mapOf("a" to 1L, "b" to "x")
    println(m["a"] is Long)
    println(m["b"] is Long)
    println(m["b"] is String)
}
