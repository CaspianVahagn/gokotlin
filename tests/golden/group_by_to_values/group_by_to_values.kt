class K(val n: Int) {
    override fun equals(other: Any?): Boolean = other is K && other.n == n
    override fun hashCode(): Int { println("hash $n"); return n }
    override fun toString() = "K$n"
}
fun key(s: String): Int { println("key $s"); return s.length }
fun value(s: String): Char { println("value $s"); return s[0] }
fun main() {
    val w = listOf("a", "bb", "c", "dd")
    println(w.groupByTo(mutableMapOf<Int, MutableList<Char>>(), { it.length }, { it[0] }).toSortedString())
    println(w.groupByTo(linkedMapOf<Int, MutableList<Char>>(), { key(it) }, { value(it) }))
    println(w.groupByTo(linkedMapOf<Int, MutableList<Char>>(), ::key, ::value))
    val dest = linkedMapOf(1 to mutableListOf<Any>("start"))
    val r = w.groupByTo(dest, { it.length }) { it + "!" }
    println("$r ${r === dest}")
    val k = mutableMapOf<K, MutableList<Int>>()
    listOf(1, 2, 3).groupByTo(k, { K(it % 2) }, { println("v $it"); it * 10 })
    println(k.size)
    println(k[K(1)])
    println(arrayOf("x", "yy").groupByTo(linkedMapOf<Int, MutableList<String>>(), { it.length }, { it.uppercase() }))
    println(intArrayOf(1, 2, 3).groupByTo(linkedMapOf<Boolean, MutableList<Int>>(), { it > 1 }, { it * 2 }))
    println("hello".groupByTo(linkedMapOf<Char, MutableList<Int>>(), { it }, { it.code }))
    println(sequenceOf(1, 2, 3, 4).filter { it > 1 }.groupByTo(linkedMapOf<Int, MutableList<String>>(), { it % 2 }, { "n$it" }))
    println(setOf(5).groupByTo(linkedMapOf<Int, MutableList<Int?>>(), { it }, { if (it > 5) it else null }))
    println(mapOf("a" to 1).entries.groupByTo(linkedMapOf<String, MutableList<Int>>(), { it.key }, { it.value }))
    val wide = linkedMapOf<Any, MutableList<Any?>>()
    w.groupByTo(wide, { it.length }, { it.length + 1 })
    println(wide)
    val it: Iterable<String> = w
    println(it.groupByTo(linkedMapOf<Int, MutableList<Unit>>(), { it.length }, { println(it) }).keys)
    w.groupByTo(linkedMapOf<Int, MutableList<Char>>(), { it.length }, { return })
    println("never")
}
fun Map<Int, List<Char>>.toSortedString() = keys.sorted().joinToString { "$it=${this[it]}" }
