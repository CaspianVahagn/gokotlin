// P-454: an overload of a member that the runtime finds through a Go interface (`CompareTo`, `Next`, `Iterator`, `Close`, `Compare`) does not rename the override.
class P(val n: Int) : Comparable<P> {
    fun compareTo(s: String): Int = 99

    override fun compareTo(other: P): Int = other.n - n
}

class Q(val n: Int) : Comparable<Q> {
    override fun compareTo(other: Q): Int = n - other.n

    operator fun compareTo(x: Int): Int = n - x

    fun compareTo(): String = "none"
}

/** The overload is in the subclass, the override in the base class. */
open class Base(val n: Int) : Comparable<Base> {
    override fun compareTo(other: Base): Int = other.n - n
}

class Sub(n: Int) : Base(n) {
    fun compareTo(s: String): Int = n + s.length
}

/** And the reverse. */
open class Named(val n: Int) {
    fun compareTo(s: String): Int = n - s.length

    open fun compareTo(d: Double): Int = 7
}

class Ranked(n: Int) : Named(n), Comparable<Ranked> {
    override fun compareTo(other: Ranked): Int = n - other.n

    override fun compareTo(d: Double): Int = 8
}

interface Lengthy {
    fun compareTo(s: String): Int
}

class Word(val s: String) : Lengthy, Comparable<Word> {
    override fun compareTo(other: Word): Int = s.length - other.s.length

    override fun compareTo(s: String): Int = this.s.length - s.length
}

data class Version(val major: Int, val minor: Int) : Comparable<Version> {
    override fun compareTo(other: Version): Int = compareValuesBy2(this, other)

    fun compareTo(text: String): Int = compareTo(Version(text.substringBefore(".").toInt(), text.substringAfter(".").toInt()))
}

fun compareValuesBy2(a: Version, b: Version): Int = if (a.major != b.major) a.major - b.major else a.minor - b.minor

enum class Level {
    LOW, HIGH;

    fun compareTo(s: String): Int = name.length - s.length
}

class Box<T : Comparable<T>>(val v: T) : Comparable<Box<T>> {
    override fun compareTo(other: Box<T>): Int = if (v < other.v) -1 else if (v > other.v) 1 else 0

    fun compareTo(other: T): Int = if (v < other) -1 else 1
}

class Countdown(var n: Int) : Iterator<Int> {
    override fun hasNext(): Boolean = n > 0

    override fun next(): Int = n--

    fun next(step: Int): Int {
        n -= step
        return n
    }

    fun hasNext(least: Int): Boolean = n > least
}

class Range(val n: Int) : Iterable<Int> {
    override fun iterator(): Iterator<Int> = Countdown(n)

    fun iterator(from: Int): Iterator<Int> = Countdown(from)
}

class Res(val name: String) : AutoCloseable {
    override fun close() {
        println("close $name")
    }

    fun close(why: String) {
        println("close $name: $why")
    }
}

class ByLength : Comparator<String> {
    override fun compare(a: String, b: String): Int = a.length - b.length

    fun compare(a: String, b: Int): Int = a.length - b
}

fun <T : Comparable<T>> largest(xs: List<T>): T {
    var m = xs[0]
    for (x in xs) if (x > m) m = x
    return m
}

fun main() {
    val ps = listOf(P(1), P(3), P(2))
    println(ps.sorted().map { it.n })
    println(ps.max().n)
    println(ps.maxOf { it.n })
    println(ps.sortedBy { it }.map { it.n })
    println(P(1) < P(2))
    println(largest(ps).n)
    println(P(1).compareTo("x"))

    val qs = listOf(Q(1), Q(3), Q(2))
    println(qs.sorted().map { it.n })
    println(qs.max().n)
    println(qs.maxOf { it.n })
    println(qs.sortedBy { it }.map { it.n })
    println(Q(1) < Q(2))
    println(Q(5) > 4)
    println(largest(qs).n)
    println(Q(1).compareTo())

    val bs: List<Base> = listOf(Sub(1), Base(3), Sub(2))
    println(bs.sorted().map { it.n })
    println(Sub(1) < Base(2))
    println(Sub(1).compareTo("ab"))

    val rs = listOf(Ranked(2), Ranked(1))
    println(rs.sorted().map { it.n })
    println(largest(rs).n)
    println(rs[0].compareTo("ab"))
    val named: Named = rs[0]
    println(named.compareTo(1.5))
    println(named.compareTo("a"))

    val ws = listOf(Word("abc"), Word("a"))
    println(ws.sorted().map { it.s })
    val lengthy: Lengthy = ws[0]
    println(lengthy.compareTo("abcd"))

    println(listOf(Version(1, 10), Version(1, 9)).sorted())
    println(Version(1, 2).compareTo("1.3"))
    println(Level.HIGH.compareTo("abc"))
    println(Level.LOW < Level.HIGH)
    println(listOf(Level.HIGH, Level.LOW).sorted())

    println(listOf(Box("b"), Box("a")).sorted().map { it.v })
    println(largest(listOf(Box(1), Box(2))).v)
    println(Box(1).compareTo(5))

    for (i in Range(3)) print("$i ")
    println(Range(4).map { it })
    println(Range(1).iterator(5).next())
    val c = Countdown(9)
    println(c.next(2))
    println(c.hasNext(8))
    val r: AutoCloseable = Res("a")
    r.close()
    Res("b").close("done")
    println(listOf("ccc", "a", "bb").sortedWith(ByLength()))
    println(ByLength().compare("abc", 1))
}
