// P-669: maxOf / minOf with a selector of any Comparable, and of three, four and more values.

class Ver(val a: Int, val n: String) : Comparable<Ver> { override fun compareTo(other: Ver) = a - other.a; override fun toString() = "$n$a" }
enum class Lvl { LOW, MID, HIGH }
data class Item(val name: String, val lvl: Lvl, val v: Ver, val s: Short, val price: Double)
fun <T : Comparable<T>> big(a: T, b: T, c: T): T = maxOf(a, b, c)
fun <T, K : Comparable<K>> List<T>.topKey(f: (T) -> K): K = maxOf { f(it) }
fun <T, K : Comparable<K>> List<T>.topKeyOr(f: (T) -> K): K? = maxOfOrNull(f)
fun eff(x: Int): Int { println("eff$x"); return x }
fun effs(x: String): String { println("e$x"); return x }
fun main() {
    val items = listOf(Item("bb", Lvl.MID, Ver(2, "x"), 3, 1.5), Item("a", Lvl.HIGH, Ver(2, "y"), 1, 0.5), Item("ccc", Lvl.LOW, Ver(1, "z"), 2, 2.5))
    println(items.maxOf { it.name }); println(items.minOf { it.name })
    println(items.maxOf { it.lvl }); println(items.minOf { it.lvl })
    println(items.maxOf { it.v }); println(items.minOf { it.v })
    println(items.maxOf { it.s }); println(items.minOf { it.name.length.toShort() })
    println(items.maxOf { it.price }); println(items.minOf { it.price.toFloat() }); println(items.maxOf { it.s.toLong() }); println(items.maxOf { it.name.length })
    println(items.maxOf { it.name.first() }); println(items.minOf { it.s.toByte() }); println(items.maxOf { it.s > 1 }); println(items.maxOf { it.s.toUInt() })
    println(items.maxOf(Item::name)); println(items.minOf(Item::s)); println(items.maxOf(Item::price)); println(items.maxOfOrNull(Item::lvl))
    val none = emptyList<Item>()
    println(none.maxOfOrNull { it.name }); println(none.minOfOrNull { it.lvl }); println(none.minOfOrNull { it.v }); println(none.maxOfOrNull { it.s })
    try { none.maxOf { it.name } } catch (e: NoSuchElementException) { println("empty") }
    println(sequenceOf("b", "a").maxOfOrNull { it }); println(sequenceOf("b", "a").minOf { it }); println(listOf("b", "a").maxOf { it })
    println(sequenceOf("b", "a").minOfOrNull { it.uppercase() }); println(items.minOfOrNull { it.v })
    println(arrayOf("x", "y").maxOf { it + "!" }); println(arrayOf("x", "y").minOfOrNull { it }); println(intArrayOf(3, 12).maxOf { it.toString() })
    println(setOf(3, 12).maxOf { "$it" }); println((1..12).maxOf { "$it" }); println((1..12).minOfOrNull { "$it" })
    val m = linkedMapOf("k" to 1, "j" to 2)
    println(m.maxOf { it.key }); println(m.minOf { (k, v) -> "$v$k" }); println(m.maxOfOrNull { it.key }); println(m.minOfOrNull { it.key }); println(m.minOfOrNull { it.value }); println(m.minOfOrNull { it.value * 1.5 })
    println("hello".maxOf { it }); println("hello".minOf { "$it" }); println("hello".maxOfOrNull { it }); println("".minOfOrNull { it }); println("ab".minOfOrNull { it.code }); println("ab".maxOfOrNull { it.code / 2.0 })
    println(maxOf(1, 2, 3, 4)); println(minOf(4, 3, 2, 1)); println(maxOf(1.0, 2.0, 3.0, 4.0)); println(maxOf(1L, 5L, 3L, 4L)); println(minOf(1f, 2f, 0.5f, 3f))
    println(maxOf(eff(1), eff(3), eff(2), eff(0))); println(maxOf(1, 9, 2, 3, 4)); println(minOf(5, 4, 3, 2, 7, 8))
    val a: Short = 3; val b: Short = 9; val c: Short = 4; println(maxOf(a, b, c)); println(minOf(a, b, c)); println(maxOf(a, b, c, a)); println(minOf(a, b, c, a, b))
    val x: Byte = 3; val y: Byte = 9; val z: Byte = 4; println(maxOf(x, y, z)); println(minOf(x, y, z)); println(minOf(x, y, z, x)); println(maxOf(x, y, z, x, y))
    println(maxOf("a", "b", "c")); println(minOf("b", "a", "c")); println(maxOf("a", "d", "b", "c")); println(minOf("d", "b", "c", "a", "e"))
    println(maxOf(effs("a"), effs("c"), effs("b"))); println(maxOf(effs("a"), effs("c"), effs("b"), effs("d")))
    println(maxOf(Ver(1, "p"), Ver(1, "q"), Ver(1, "r"))); println(maxOf(Ver(1, "p"), Ver(2, "q"), Ver(2, "r"), Ver(0, "s"))); println(minOf(Ver(1, "p"), Ver(1, "q"), Ver(3, "r"), Ver(1, "s")))
    println(maxOf('a', 'c', 'b')); println(maxOf(Lvl.LOW, Lvl.HIGH, Lvl.MID)); println(maxOf(1u, 4u, 2u)); println(maxOf(true, false, false))
    val rest = intArrayOf(7, 8, 2); println(maxOf(3, *rest)); println(minOf(3, *rest)); println(maxOf(3, *intArrayOf())); val rs = arrayOf("p", "z"); println(maxOf("q", *rs)); println(maxOf(1, 2, *rest, 11))
    println(maxOf(1.0, Double.NaN, 3.0, 4.0)); println(minOf(1.0, 2.0, 3.0, Double.NaN, 4.0)); println(maxOf(-0.0, 0.0, -0.0, -0.0)); println(minOf(0.0, 0.0, -0.0, 0.0, 0.0)); println(maxOf(1f, 2f, Float.NaN, 0f, 3f))
    println(listOf(1.0, Double.NaN, 2.0).maxOf { it }); println(listOf(1.0, Double.NaN, 2.0).minOfOrNull { it }); println(listOf(1f, Float.NaN).minOf { it })
    println(maxOf("aa", "b", "ccc", "d", comparator = compareBy { it.length })); println(minOf("aa", "b", "ccc", "d", comparator = compareBy { it.length }))
    println(big("a", "c", "b")); println(big(1, 3, 2)); println(big(1.0, Double.NaN, 2.0)); println(items.topKey { it.name }); println(items.topKey { it.price }); println(items.topKeyOr { it.lvl }); println(none.topKeyOr { it.name })
    val best = items.maxOfOrNull { it.name } ?: "-"; println(best.length)
    val w: Long = items.maxOf { it.s.toLong() }; println(w); val l: Long = maxOf(1L, 2L, 3L, 4L); println(l)
    println(items.maxOf { if (it.s > 1) it.name else return }) 
}
