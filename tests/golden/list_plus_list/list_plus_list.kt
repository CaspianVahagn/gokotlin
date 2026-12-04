// P-63: `a + b` with a collection on the right is the Iterable form, `a + x` appends one element
class Flag(val name: String)

val jvm = listOf(Flag("a"), Flag("b"))
val native = listOf(Flag("c"))

fun main() {
    val c: List<Flag> = jvm + native
    println(c.size)
    for (f in c) println(f.name)
    val xs = listOf(1, 2) + listOf(3)
    println(xs)
    println(xs + 4)
    println(xs + arrayOf(5, 6))
    println(xs - listOf(1, 3))
    println(xs - 2)
    val s = setOf(1, 2) + 3
    println(s.sorted())
    println((s + listOf(7, 1)).sorted())
    println((s - 1).sorted())
    println((s - setOf(1, 2)).sorted())
    val m = mapOf("a" to 1) + ("b" to 2)
    println(m.keys.sorted())
    val m2 = m + mapOf("a" to 9, "c" to 3)
    println(m2["a"])
    println(m2.size)
    println((m2 - "a").keys.sorted())
    val ys = listOf("x") + setOf("y")
    println(ys)
}
