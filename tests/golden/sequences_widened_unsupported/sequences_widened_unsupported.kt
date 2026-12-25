fun maps(xs: Sequence<Map<String, Any>>) = println(xs.toList())
fun main() {
    val m = sequenceOf(mapOf("a" to 1))
    maps(m)
}
