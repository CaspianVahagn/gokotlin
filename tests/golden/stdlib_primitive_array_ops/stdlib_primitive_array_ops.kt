// P-335 (MK-25, MK-15, MK-14, MK-16, MK-10, MK-09): the operations over primitive arrays and maps that goktmark reached for. The array operations are
// `for _, b := range bs` loops (no closure), `x in intArray` is `slices.Contains`, `===` of two arrays is the identity of the backing memory.
fun main() {
    val bs = "hello".toByteArray()
    val l = 'l'.code.toByte()
    println(bs.all { it > 0 })
    println(bs.any { it == l })
    println(bs.none { it < 0 })
    println(bs.count { it == l })
    bs.forEach { print(it.toInt() and 0xff) }
    println()
    println(bs.indexOfFirst { it == l })
    println(bs.contains(104))
    println(bs.lastIndex)
    println(bs.any())
    println(bs.none())
    println(bs.count())

    val ints = intArrayOf(3, 4, 5)
    println(ints.contains(4))
    println(4 in ints)
    println(9 !in ints)
    println(ints.lastIndex)
    ints.forEachIndexed { i, x -> print("$i=$x ") }
    println()
    println(doubleArrayOf(1.5, 2.5).any { it > 2.0 })
    println(longArrayOf(1L, 2L).count { it > 1L })
    println(charArrayOf('a', 'b').indexOfFirst { it == 'b' })
    println(booleanArrayOf(true, false).all { it })
    println(shortArrayOf(1, 2).contains(2))
    println(floatArrayOf(1f).lastIndex)
    println(arrayOf("a", "b").lastIndex)

    val list = mutableListOf(1)
    list.addAll(arrayOf(2, 3))
    println(list)
    val set = mutableSetOf(1)
    set.addAll(arrayOf(1, 2))
    println(set.size)

    val m = mapOf("a" to 1, "b" to 2)
    println("a" in m)
    println("z" in m)
    println("z" !in m)
    println(listOf(1, 2, 3).sum())
    println(setOf(1, 2, 3).sum())
    val col: Collection<Int> = listOf(4, 5)
    println(col.sum())
    println(setOf(1L, 2L).sum())
    println(setOf(1.5, 2.5).sum())

    val e = emptyArray<String>()
    println(e.size)

    val hm = HashMap(m)
    hm["c"] = 3
    println(hm.size)
    println(m.size)
    val lm = LinkedHashMap(m)
    lm.remove("a")
    println(lm.size)
    println(m.size)

    val sb = StringBuilder("abc")
    println(sb.length)
    sb.append("de")
    println(sb.length)

    val x = ByteArray(2)
    val y = x
    println(x === y)
    println(x !== y)
    println(x === ByteArray(2))
    println(x !== ByteArray(2))
    val ia = intArrayOf(1)
    println(ia === ia)
    println(ia === intArrayOf(1))
}
