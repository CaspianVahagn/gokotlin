// Whole-value reads of a local MutableList / MutableSet / MutableMap that nothing else holds (P-23, Q203): the plain slice is printed, compared and hashed
fun main() {
    val xs = mutableListOf(1, 2)
    xs.add(3)
    println(xs)
    print(xs)
    println()
    println("xs=$xs")
    println(xs.toString())
    println(xs == mutableListOf(1, 2, 3))
    println(xs.hashCode() == listOf(1, 2, 3).hashCode())
    val ys = mutableListOf("a", "b")
    println("size ${ys.size} $ys")
    val zs = mutableListOf(7)
    val any: Any = zs // shares zs: boxed, printed through the box
    zs.add(8)
    println(any)

    val set = mutableSetOf(1)
    set.add(2)
    println(set)
    println("set=$set")
    println(set == mutableSetOf(2, 1))

    val m = mutableMapOf("k" to 1)
    m["j"] = 2
    println(m.size)
    println(m["k"])
    println(m == mutableMapOf("k" to 1, "j" to 2))
}
