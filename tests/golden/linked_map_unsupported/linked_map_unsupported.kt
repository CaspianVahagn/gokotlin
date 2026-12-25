// P-506: what a Map and a LinkedHashMap have in common has no Go type; a linked type with a star projection is not tested, a class cannot implement one
class Mine : LinkedHashMap<String, Int> by linkedMapOf<String, Int>()
fun f(m: MapLike<String, Int>) = m.size
fun main() {
    val c = true
    val l = linkedMapOf("a" to 1)
    val x = if (c) mutableMapOf("a" to 1) else l
    println(x.size)
    val y = listOf(mapOf("a" to 1), l)
    println(y)
    val any: Any = l
    if (any is LinkedHashMap<*, *>) println("yes")
    println((any as LinkedHashMap<String, Int>)["a"])
    println(any as? LinkedHashSet<Int>)
    if (any is Map<*, *>) println("map")
}
fun setLike(c: Boolean) = if (c) mutableSetOf(1) else linkedSetOf(2)
