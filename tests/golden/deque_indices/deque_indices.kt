// P-877: `indices` and `lastIndex` of an `ArrayDeque`
class Q(val d: ArrayDeque<String>) { fun last() = d[d.lastIndex]; val n get() = d.lastIndex }
fun make(): ArrayDeque<Int> { println("make"); return ArrayDeque(listOf(7, 8, 9)) }
fun <T> dump(d: ArrayDeque<T>) { for (i in d.indices) print("$i=${d[i]} "); println(d.lastIndex) }
fun nul(d: ArrayDeque<Int>?) = d?.lastIndex
fun main() {
    val d = ArrayDeque(listOf(1, 2, 3))
    d.addFirst(0); d.removeLast()
    println(d.indices); println(d.lastIndex); println(d.indices.first); println(d.indices.last); println("${d.indices}")
    for (i in d.indices) println("$i ${d[i]}")
    for (i in d.indices.reversed()) print(d[i]); println()
    for (i in d.indices step 2) print(d[i]); println()
    for (i in d.lastIndex downTo 0) print(d[i]); println()
    println(2 in d.indices); println(3 in d.indices); println(-1 !in d.indices)
    println(d.indices.map { d[it] * 2 }); println(d.indices.toList()); println(d.indices.sum()); println(d.indices.filter { d[it] > 0 }); println(d.indices.isEmpty()); println(d.indices.count())
    val r = d.indices; println(r.last); for (i in r) print(i); println(); println(r.first)
    d.indices.forEach { print(it) }; println()
    val e = ArrayDeque<Int>(); println(e.indices); println(e.lastIndex); println(e.indices.isEmpty()); for (i in e.indices) println("never"); println(0 in e.indices)
    for (i in d.indices) { if (i == 0) d.addLast(99); print(d[i]) }; println(d)
    for (i in make().indices) print(i); println(); println(make().lastIndex); println(1 in make().indices); println(make().indices)
    dump(d); dump(ArrayDeque(listOf("a", "b"))); println(Q(ArrayDeque(listOf("x", "y"))).last()); println(Q(ArrayDeque()).n)
    println(nul(null)); println(nul(d)); val lists = listOf(ArrayDeque(listOf(1)), ArrayDeque()); println(lists.map { it.lastIndex }); println(lists.map { it.indices.last })
    println(listOf(5, 6, 7, 8).slice(ArrayDeque(listOf(1, 2)).indices)); println("hello".substring(d.indices))
    val last = d.lastIndex; println(d[last]); println(if (d.lastIndex > 1) "long" else "short"); d[d.lastIndex] = 5; println(d)
    println(d.indices == 0..3); for ((i, x) in d.withIndex()) print("$i$x "); println()
    var k = d.lastIndex; while (k >= 0) { print(d[k]); k-- }; println(); println(d.indices.firstOrNull { d[it] == 2 }); println(d.indices.any { d[it] == 5 })
    println(d.run { lastIndex }); println(with(d) { indices.last }); d.lastIndex.let { println(it) }
}
