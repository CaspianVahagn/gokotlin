fun <T, S : T> Iterable<S>.p(t: T): List<T> = this + t
fun <T> q(xs: Iterable<T>): List<T?> = xs + null
inline fun <reified T> r(xs: Iterable<T>, x: T): Int { var n = 0; for (y in xs) { val z: T = y; if (z == x) n++ }; return n }
@JvmInline value class Id(val n: Int)
enum class C { A, B }
fun main() {
    val xs: Iterable<Int> = listOf(3, 1, 2)
    println("a " + xs.p(null as Int?) + xs.p<Any, Int>("z"))
    println("b " + q<Int?>(listOf(1, null)))
    println("c " + r(xs, null) + r<Int?>(xs, 1))
    val ids: Iterable<Id> = listOf(Id(1))
    println("d " + (ids + null) + (ids + null)[0]!!.n)
    val cs: Iterable<C> = listOf(C.A)
    println("e " + (cs + null) + (cs + null).contains(C.A))
    val ps: Iterable<Pair<Int, String>> = listOf(1 to "a")
    println("f " + (ps + null))
    val ls: Iterable<List<Int>> = listOf(listOf(1))
    println("g " + (ls + null) + (ls + null)[1].isNullOrEmpty() + ((ls + null)[1] == null))
    val fs: Iterable<(Int) -> Int> = listOf({ it + 1 })
    println("h " + (fs + null).size + (fs + null)[0]!!(1) + ((fs + null)[1] == null))
    val big = xs + 1.5
    println("i " + big)
    for (x: Any? in xs) { val s = x as? Int; println("j $s ${x is Int}") }
    println("k " + xs.chunked<Int?>(2) + xs.windowed<Int?>(2) + xs.zipWithNext<Int?>())
    println("l " + xs.first<Int?>() + xs.last<Int?>() + xs.drop<Int?>(1) + xs.take<Int?>(1) + xs.partition<Int?> { it == 1 })
    println("m " + xs.sortedWith<Int?>(nullsFirst(naturalOrder())) + xs.maxWithOrNull<Int?>(nullsFirst(naturalOrder())))
    println("n " + xs.firstOrNull<Int?> { it == null } + xs.associateBy<Int?, String> { "$it" }["3"] + xs.groupBy<Int?, Boolean> { it == null }[false])
    println("o " + xs.elementAt<Int?>(1) + xs.reversed<Int?>() + xs.toList<Int?>())
    println("p " + xs.fold(null as Int?) { a, b -> maxOf(a ?: 0, b) } + xs.any<Int?> { it == null } + xs.count<Int?> { it != null })
    val l: List<Int?> = buildList { addAll(xs); add(null) }
    println("q " + l)
    val y = xs + null
    println("r " + y.filterNotNull().sum() + y.map { it ?: 9 })
    val u: Iterable<UInt> = listOf(1u)
    println("s " + (u + null))
    val acc = mutableListOf<Int?>(null)
    acc += xs
    acc.addAll(xs)
    println("t " + acc)
}
