// P-410 (Q710): `zeroValue<T>()` of a known `T` is the Go literal where the value is stored or returned (`return 0`, `x = int64(0)`, `var p *int64 = nil`);
// as an operand it stays `*new(T)`, a run-time value: a literal would be a constant that Go checks at compile time (`10 / 0`, `uint32(0) - 1`).
// An array and a hash-keyed set or map are the empty value (`[]int{}`, `rt.HashSetOf[float64]()`), a nil slice being the `null` of `IntArray?`.

inline fun <reified T> zero(): T = zeroValue<T>()

// `return` with the declared result type: the untyped literal
fun zeroInt(): Int = zeroValue<Int>()
fun zeroLong(): Long = zeroValue<Long>()
fun zeroText(): String = zeroValue<String>()
fun zeroFlag(): Boolean = zeroValue<Boolean>()
fun zeroRatio(): Double = zeroValue<Double>()
fun zeroBox(): Long? = zeroValue<Long?>()
fun zeroNames(): List<String> = zeroValue<List<String>>()

// a result of another type: the literal keeps the type of `T`
fun anyLong(): Any = zeroValue<Long>()
fun anyText(): Any? = zeroValue<Long?>()

// arrays and hash-keyed collections: an empty one, never nil
fun zeroInts(): IntArray = zeroValue<IntArray>()
fun zeroWords(): Array<String> = zeroValue<Array<String>>()
fun zeroDoubles(): Set<Double> = zeroValue<Set<Double>>()
fun zeroWeights(): Map<Double, String> = zeroValue<Map<Double, String>>()

class Holder(var count: Long, var label: String)

fun main() {
    println("${zeroInt()} ${zeroLong()} '${zeroText()}' ${zeroFlag()} ${zeroRatio()} ${zeroBox()} ${zeroNames()}")
    println("${anyLong()} ${anyText()}")

    // assignments and fields: typed where the target's type is not seen
    var n = 5L
    n = zeroValue<Long>()
    val h = Holder(3, "x")
    h.count = zeroValue<Long>()
    h.label = zero<String>()
    println("$n ${h.count} '${h.label}'")

    // an element of a literal
    val xs = listOf(zeroValue<Long>(), 7L)
    println(xs)

    // operands: a run-time zero, Kotlin's semantics (an exception, a wrap-around)
    val ten = 10
    val q = try { ten / zeroValue<Int>() } catch (e: ArithmeticException) { -1 }
    println(q)
    val wrapped = zeroValue<UInt>() - 1u
    println(wrapped)
    println(zeroValue<String>().isEmpty())

    // empty arrays and collections: not null, writable where Kotlin allows
    val ints = zeroInts()
    val maybe: IntArray? = ints
    println("${ints.size} ${maybe == null} ${zeroWords().size}")
    val ds = zeroDoubles()
    println("${ds.size} ${1.5 in ds} ${zeroWeights().size} ${zeroWeights()[1.0]}")
    val local = zeroValue<IntArray>()
    println(local.isEmpty())
}
