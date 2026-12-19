data class Point(val x: Int, val y: Int)

fun main() {
    val m = mutableMapOf("a" to 1, "b" to 2)
    println(m.putIfAbsent("a", 10))
    println(m.putIfAbsent("c", 3))
    println(m.size)
    println(m["c"])
    val n = mutableMapOf<String, Int?>("k" to null)
    println(n.putIfAbsent("k", 5))
    println(n)
    println(m.containsValue(2))
    println(m.containsValue(9))
    val pm = mutableMapOf("p" to Point(1, 2))
    println(pm.containsValue(Point(1, 2)))
    println(pm.containsValue(Point(2, 1)))
    val s = mutableSetOf("x")
    s += "y"
    s += listOf("z")
    println(s.size)
    println("y" in s)
}
