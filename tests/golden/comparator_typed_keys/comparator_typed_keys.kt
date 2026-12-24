// P-468: a key with a known non-null type is compared without boxing; every other key keeps rt.CompareValues. The values are the same.
data class Row(val id: Int, val big: Long, val name: String, val c: Char, val d: Double, val f: Float, val opt: Int?, val u: UInt, val flag: Boolean)

class Version(val major: Int) : Comparable<Version> {
    override fun compareTo(other: Version): Int = major - other.major
}

enum class Level { LOW, HIGH }

class Ranked(val level: Level, val version: Version)

fun <K : Comparable<K>> compareKeys(a: K, b: K): Int = compareValues(a, b)

open class Base(val v: Int) : Comparable<Base> {
    override fun compareTo(other: Base): Int = v - other.v
}

class Sub(v: Int) : Base(v)

value class Rank(val v: Int) : Comparable<Rank> {
    override fun compareTo(other: Rank): Int = other.v - v
}

class Keys(val k: Version, val n: Version?, val base: Base, val sub: Sub, val maybeSub: Sub?, val maybeBase: Base?, val rank: Rank, val maybeRank: Rank?)

fun byClass(xs: List<Keys>): List<Keys> = xs.sortedWith(compareBy<Keys> { it.k }.thenBy { it.n })

fun showKeys(c: Comparator<Keys>, a: Keys, b: Keys) = println("${c.compare(a, b)} ${c.compare(b, a)} ${c.compare(a, a)}")

fun classKeys() {
    val a = Keys(Version(1), null, Sub(1), Sub(1), null, null, Rank(1), null)
    val b = Keys(Version(4), Version(2), Base(3), Sub(5), Sub(2), Base(7), Rank(3), Rank(9))
    showKeys(compareBy { it.k }, a, b)
    showKeys(compareBy { it.n }, a, b)
    showKeys(compareBy { it.base }, a, b)
    showKeys(compareBy { it.sub }, a, b)
    showKeys(compareBy { it.maybeSub }, a, b)
    showKeys(compareBy { it.maybeSub }, b, Keys(b.k, b.n, b.base, b.sub, Sub(9), b.maybeBase, b.rank, b.maybeRank))
    showKeys(compareBy { it.maybeBase }, a, b)
    showKeys(compareByDescending { it.rank }, a, b)
    showKeys(compareBy { it.maybeRank }, a, b)
    println(byClass(listOf(b, a)).map { it.k.major })
}

fun show(c: Comparator<Row>, a: Row, b: Row) = println("${c.compare(a, b)} ${c.compare(b, a)} ${c.compare(a, a)}")

fun main() {
    val a = Row(1, 10L, "a", 'a', 0.0, -0.0f, null, 1u, false)
    val b = Row(2, 20L, "b", 'z', -0.0, 0.0f, 3, 4000000000u, true)
    val nan = Row(3, -5L, "", '0', Double.NaN, Float.NaN, -1, 0u, true)
    show(compareBy { it.id }, a, b)
    show(compareBy { it.big }, a, b)
    show(compareBy { it.name }, a, b)
    show(compareBy { it.c }, a, b)
    show(compareBy { it.d }, a, b)
    show(compareBy { it.d }, a, nan)
    show(compareBy { it.f }, a, b)
    show(compareBy { it.f }, b, nan)
    show(compareBy { it.opt }, a, b)
    show(compareBy { it.u }, a, b)
    show(compareBy { it.flag }, a, b)
    show(compareBy { it.name.length + it.id }, a, b)
    show(compareBy {
        val twice = it.id * 2
        twice
    }, a, b)
    show(compareByDescending<Row> { it.id }.thenBy { it.name }.thenByDescending { it.d }, a, b)
    show(compareBy<Row> { it.flag }.thenByDescending { it.big }, b, nan)

    val ranked = compareBy<Ranked> { it.level }.thenBy { it.version }
    println(ranked.compare(Ranked(Level.LOW, Version(5)), Ranked(Level.HIGH, Version(1))))
    println(ranked.compare(Ranked(Level.LOW, Version(5)), Ranked(Level.LOW, Version(2))))
    println(compareKeys("x", "y"))

    classKeys()

    val stored: Comparator<Row> = compareBy { it.name }
    println(listOf(b, a, nan).sortedWith(stored).map { it.id })
    println(listOf(b, a, nan).sortedWith(stored.thenBy { it.id }).map { it.id })
    println(listOf(b, a, nan).sortedWith(compareByDescending<Row> { it.d }.thenBy { it.id }).map { it.id })
    println(compareValues(a.id, b.id) + compareValues(a.name, b.name) + compareValues(a.opt, b.opt))
}
