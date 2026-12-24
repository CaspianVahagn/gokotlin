import go.io.fs.FileMode
import go.time.Duration
import go.time.Month
import go.time.Second

// P-472: the generated equals / hashCode of a data class compare and hash each property by its static type (`slices.Equal`, `rt.EqualsRef`, `rt.HashLong(int64(d))`,
// `rt.HashPtr(n, rt.HashInt)`), with the answers of the run-time `rt.Equals` / `rt.HashCode`: [check] asks both for every pair of values.
enum class Color { RED, GREEN, BLUE }
value class Id(val raw: Long)
value class Ratio(val raw: Double)
value class Seg(val start: Int, val stop: Int)

sealed interface Shape
data class Circle(val r: Double) : Shape
data class Square(val side: Int, val label: String?) : Shape
class Plain(val n: Int)

abstract class Entity(val id: Int)
data class User(val name: String, val roles: List<String>) : Entity(name.length)
class Admin(val user: User) : Shape

// the element compares with Go's ==
data class Strings(val xs: List<String>)
data class MaybeStrings(val xs: List<String>?)
data class Ids(val xs: List<Id>, val colors: List<Color>, val waits: List<Duration>)
data class Plains(val xs: List<Plain>)
data class Numbers(val byName: Map<String, Int>, val seen: Set<Int>)
data class MaybeNumbers(val byName: Map<String, Int>?)
data class Rows(val rows: List<List<String>>)

// by a function of rt
data class Doubles(val xs: List<Double>, val byName: Map<String, Double>)
data class MaybeInts(val xs: List<Int?>)
data class Squares(val xs: List<Square>, val maybe: List<Square?>, val byName: Map<String, Square>)
data class Pairs(val xs: List<Pair<String, Int>>)
data class Nested(val square: Square, val maybe: Square?, val pair: Pair<Int, Int>)
data class Order(val o: Int, val ok: String?, val that: Color)
data class OK(val o: Int, val s: String)
data class Offer(val price: Int, val note: String?)

// defined Go types, enums, value classes
data class Timeouts(val read: Duration, val idle: Duration?, val mode: FileMode, val maybeMode: FileMode?, val month: Month)
data class Marks(val color: Color, val maybe: Color?, val id: Id, val maybeId: Id?, val ratio: Ratio?)
data class Boxes(val i: Int?, val l: Long?, val c: Char?, val b: Boolean?, val s: String?, val d: Double?, val u: UInt?)

// what keeps the run-time comparison or the null test
data class Dynamic(val any: Any?, val shape: Shape, val maybe: Shape?, val anys: List<Any?>, val shapes: List<Shape>)
data class Mutable(val xs: MutableList<Int>, val maybe: MutableList<Int>?)
data class NullRows(val rows: List<List<Int>?>)
data class Narrow(val s: Short?, val b: Byte?, val u: UByte?)
data class Segment(val seg: Seg?)
data class Generic<T>(val value: T, val maybe: T?, val all: List<T>)
data class Keyed(val byRow: Map<List<Int>, String>)

fun same(a: Any?, b: Any?): Boolean = a == b

fun differ(a: List<String>?, b: List<String>?): Boolean = a != b

/** The matrix of `==` and the hashes of [values], and whether the hashes of equal values are equal. */
fun check(name: String, values: List<Any>) {
    val rows = values.joinToString(" ") { a -> values.joinToString("") { b -> if (a == b) "1" else "0" } }
    val agree = values.all { a -> values.all { b -> a != b || a.hashCode() == b.hashCode() } }
    println("$name: $rows | ${values.joinToString(" ") { it.hashCode().toString() }}${if (agree) "" else " HASHES DIFFER"}")
}

fun main() {
    val zero = 0.0
    val nan = zero / zero // not the bits of Double.NaN
    val lists = listOf(listOf("a", "b"), listOf("a", "b"), listOf("b", "a"), emptyList())
    check("Strings", lists.map { Strings(it) })
    check("MaybeStrings", listOf(MaybeStrings(listOf("a")), MaybeStrings(listOf("a")), MaybeStrings(null), MaybeStrings(null), MaybeStrings(emptyList())))
    check("Ids", listOf(Ids(listOf(Id(1L)), listOf(Color.RED), listOf(Second)), Ids(listOf(Id(1L)), listOf(Color.RED), listOf(Second)), Ids(listOf(Id(1L)), listOf(Color.RED), listOf(Duration(1L)))))
    val plain = Plain(1)
    println(Plains(listOf(plain)) == Plains(listOf(plain)))
    println(Plains(listOf(plain)) == Plains(listOf(Plain(1))))
    check("Numbers", listOf(Numbers(mapOf("a" to 1, "b" to 2), setOf(1, 2)), Numbers(mapOf("b" to 2, "a" to 1), setOf(2, 1)), Numbers(mapOf("a" to 1, "c" to 2), setOf(1, 2)), Numbers(emptyMap(), emptySet())))
    check("MaybeNumbers", listOf(MaybeNumbers(mapOf("a" to 1)), MaybeNumbers(mapOf("a" to 1)), MaybeNumbers(null), MaybeNumbers(null), MaybeNumbers(emptyMap())))
    check("Rows", listOf(Rows(listOf(listOf("a"), emptyList())), Rows(listOf(listOf("a"), emptyList())), Rows(listOf(listOf("a"))), Rows(emptyList())))
    check("Doubles", listOf(Doubles(listOf(1.0, Double.NaN), mapOf("x" to nan)), Doubles(listOf(1.0, nan), mapOf("x" to Double.NaN)), Doubles(listOf(0.0), emptyMap()), Doubles(listOf(-0.0), emptyMap())))
    check("MaybeInts", listOf(MaybeInts(listOf(1, null)), MaybeInts(listOf(1, null)), MaybeInts(listOf(null, 1)), MaybeInts(listOf(1, 0))))
    val sq = Square(1, "a")
    check("Squares", listOf(Squares(listOf(sq), listOf(sq, null), mapOf("k" to sq)), Squares(listOf(sq.copy()), listOf(sq.copy(), null), mapOf("k" to sq.copy())), Squares(listOf(sq), listOf(null, sq), mapOf("k" to sq))))
    check("Pairs", listOf(Pairs(listOf("a" to 1)), Pairs(listOf("a" to 1)), Pairs(listOf("a" to 2))))
    check("Nested", listOf(Nested(sq, null, 1 to 2), Nested(sq.copy(), null, 1 to 2), Nested(sq, sq, 1 to 2), Nested(sq, sq.copy(), 1 to 2), Nested(Square(1, null), sq, 1 to 2)))
    check("Order", listOf(Order(1, null, Color.BLUE), Order(1, null, Color.BLUE), Order(1, "", Color.BLUE)))
    check("Offer", listOf(Offer(1, null), Offer(1, null), Offer(2, null), Offer(1, "x"))) // the receiver is `o`
    check("OK", listOf(OK(1, "a"), OK(1, "a"), OK(1, "b"), OK(2, "a"))) // `ok`
    check("Timeouts", listOf(
        Timeouts(Second, null, FileMode(420), FileMode(420), Month(3)), Timeouts(Second, null, FileMode(420), FileMode(420), Month(3)),
        Timeouts(Duration(-1L), Second, FileMode(420), null, Month(3)), Timeouts(Duration(-1L), Second, FileMode(420), null, Month(3)), Timeouts(Duration(1L shl 40), Duration(0L), FileMode(4000000000L), null, Month(3)),
    ))
    check("Marks", listOf(Marks(Color.BLUE, Color.RED, Id(-1L), Id(5L), Ratio(nan)), Marks(Color.BLUE, Color.RED, Id(-1L), Id(5L), Ratio(Double.NaN)), Marks(Color.BLUE, null, Id(-1L), null, null)))
    check("Boxes", listOf(Boxes(1, 1L shl 40, 'c', true, "s", 1.5, 7u), Boxes(1, 1L shl 40, 'c', true, "s", 1.5, 7u), Boxes(null, null, null, null, null, null, null), Boxes(0, 0L, null, false, "", 0.0, 0u)))
    check("Dynamic", listOf(Dynamic(1, sq, null, listOf(1, null, "x"), listOf(Circle(nan))), Dynamic(1, sq.copy(), null, listOf(1, null, "x"), listOf(Circle(nan))), Dynamic(1L, sq, sq, listOf(1L), emptyList())))
    check("Mutable", listOf(Mutable(mutableListOf(1), null), Mutable(mutableListOf(1), null), Mutable(mutableListOf(1), mutableListOf()), Mutable(mutableListOf(), mutableListOf())))
    check("NullRows", listOf(NullRows(listOf(listOf(1), null)), NullRows(listOf(listOf(1), null)), NullRows(listOf(listOf(1), emptyList()))))
    check("Narrow", listOf(Narrow(1, -1, 200.toUByte()), Narrow(1, -1, 200.toUByte()), Narrow(null, null, null)))
    check("Segment", listOf(Segment(Seg(1, 2)), Segment(Seg(1, 2)), Segment(null), Segment(Seg(0, 0))))
    check("Generic", listOf(Generic("a", null, listOf("a")), Generic("a", null, listOf("a")), Generic("a", "a", listOf("a")), Generic(1, 1, listOf(1))))
    check("Keyed", listOf(Keyed(mapOf(listOf(1) to "a")), Keyed(mapOf(listOf(1) to "a")), Keyed(mapOf(listOf(2) to "a"))))

    // `other` is another class, null, a class of the same base, an object that holds an equal one
    val user = User("ann", listOf("dev"))
    println("${user.equals(null)} ${user.equals("ann")} ${same(user, Admin(user))} ${same(Admin(user), user)} ${same(user, User("ann", listOf("dev")))} ${same(user, null)}")
    println("${same(Id(1L), 1L)} ${same(Id(1L), Id(1L))} ${same(Seg(1, 2), Seg(1, 2))} ${same(Ratio(nan), Ratio(Double.NaN))}")

    // the same comparisons outside of a data class
    val xs = listOf("a", "b")
    val none: List<String>? = if (xs.size > 5) xs else null
    println("${xs == lists[0]} ${xs != lists[2]} ${none == xs} ${xs == none} ${none == lists[3]}")
    println("${differ(none, xs)} ${differ(none, none)} ${differ(xs, lists[0])} ${differ(none, emptyList())}")
    println("${listOf(nan) == listOf(Double.NaN)} ${listOf(0.0) == listOf(-0.0)} ${listOf(sq) == listOf(sq.copy())} ${sq == sq.copy()} ${sq != sq.copy(side = 2)}")
    println("${Second.hashCode()} ${Color.BLUE.hashCode()}")
}
