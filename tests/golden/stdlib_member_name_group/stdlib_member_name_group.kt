// P-697: one Go name for a member of a stdlib interface and every member of the program that shares its override group
import go.fmt.Stringer

interface Shut { fun close() }
class Both : AutoCloseable, Shut { override fun close() { println("Both closed") } }

// inherited from a base class that does not implement AutoCloseable
open class Base { fun close() { println("Base closed") } }
class Derived : Base(), AutoCloseable

// two interfaces of the program, one of them with a class that is AutoCloseable
interface Stop { fun close() }
class Plain : Shut, Stop { override fun close() { println("Plain closed") } }
class Stopper : Stop, AutoCloseable { override fun close() { println("Stopper closed") } }

// delegation
class Impl : Shut { override fun close() { println("Impl closed") } }
class ByShut(s: Shut) : AutoCloseable, Shut by s
class Source : AutoCloseable { override fun close() { println("Source closed") } }
class ByCloseable(a: AutoCloseable) : AutoCloseable by a, Shut

// an overload keeps its parameter types in its name
interface Force { fun close(); fun close(force: Boolean) }
class Forced : AutoCloseable, Force {
    override fun close() { println("Forced closed") }
    override fun close(force: Boolean) { println("Forced $force") }
}

// private and internal declarations
private interface Hidden { fun close() }
private class Secret : AutoCloseable, Hidden { override fun close() { println("Secret closed") } }

// close() and compare() of an interface or abstract class that only inherits them
interface Marked : AutoCloseable { fun mark() = "marked" }
class Mark : Marked { override fun close() { println("Mark closed") } }
abstract class Shape : AutoCloseable
class Round : Shape() { override fun close() { println("Round closed") } }
interface Order : Comparator<Int>
class Down : Order { override fun compare(a: Int, b: Int) = b - a }

interface Steps { fun next(): Int; fun hasNext(): Boolean }
class Counter : Iterator<Int>, Steps {
    private var i = 0
    override fun next() = i++
    override fun hasNext() = i < 3
}

interface Walk { operator fun iterator(): Iterator<Int> }
class Pairs : Iterable<Int>, Walk { override fun iterator(): Iterator<Int> = listOf(1, 2).iterator() }

interface Ranked { fun compareTo(other: Score): Int }
class Score(val points: Int) : Comparable<Score>, Ranked { override fun compareTo(other: Score) = points - other.points }

interface Sorts { fun compare(a: Int, b: Int): Int }
class Backwards : Comparator<Int>, Sorts { override fun compare(a: Int, b: Int) = b - a }

// a Go interface beside them
interface Named { fun string(): String }
class Label : Stringer, AutoCloseable, Named {
    override fun string() = "Label"
    override fun close() { println("Label closed") }
}

fun shut(a: AutoCloseable) = a.close()

fun main() {
    shut(Both()); val s: Shut = Both(); s.close()
    shut(Derived()); Derived().use { println("use Derived") }; val b: Base = Derived(); b.close()
    val p: Shut = Plain(); p.close(); val q: Stop = Plain(); q.close(); shut(Stopper()); val r: Stop = Stopper(); r.close()
    shut(ByShut(Impl())); ByShut(Impl()).use { println("use ByShut") }
    shut(ByCloseable(Source())); val t: Shut = ByCloseable(Source()); t.close()
    shut(Forced()); val f: Force = Forced(); f.close(); f.close(true)
    shut(Secret()); val h: Hidden = Secret(); h.close()
    val o = object : AutoCloseable, Shut { override fun close() { println("object closed") } }
    shut(o); o.use { println("use object") }; val os: Shut = o; os.close()

    val m: Marked = Mark(); println(m.mark()); m.close(); m.use { println("use Marked") }
    val sh: Shape = Round(); sh.close(); Round().use { println("use Round") }
    val d: Order = Down(); println(d.compare(1, 2)); println(listOf(1, 3, 2).sortedWith(d))

    val steps: Steps = Counter()
    while (steps.hasNext()) println(steps.next())
    for (x in Counter()) println(x)
    val walk: Walk = Pairs()
    for (x in walk) println(x)
    println(Pairs().map { it * 2 })
    val ranked: Ranked = Score(1)
    println(ranked.compareTo(Score(2)))
    println(listOf(Score(3), Score(1)).sorted().map { it.points })
    val sorts: Sorts = Backwards()
    println(sorts.compare(1, 2))
    println(listOf(1, 3, 2).sortedWith(Backwards()))

    val label: Named = Label(); println(label.string())
    val g: Stringer = Label(); println(g.string())
    shut(Label())
}
