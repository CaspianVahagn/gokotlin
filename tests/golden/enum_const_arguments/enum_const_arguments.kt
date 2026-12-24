// P-470: an entry argument that reads `const val`s is a constant in the table

const val PUBLISH = 1
const val WILL = 2
const val PREFIX = "mq"
const val WIDE = 5000000000L
const val HUGE = 9223372036854775807L
const val ON = true

class Limits {
    companion object {
        const val ZERO = 0
    }
}

enum class Id(val code: Int, val packets: Int) {
    FORMAT(0x01, PUBLISH or WILL),
    EXPIRY(0x02, PUBLISH),
    TOPIC(0x23, (WILL shl 4) + PUBLISH * 3 - 1),
}

enum class Text(val s: String, val n: Long, val flag: Boolean) {
    A(PREFIX + "-a", WIDE, ON),
    B("$PREFIX-b", WIDE * 2, !ON),
}

// the constructor computes with the parameter: the argument stays a variable, Go must not fold `p * 2` of the constants
enum class Derived(p: Long) {
    MAX(HUGE),
    SMALL(WIDE);

    val twice = p * 2
    val low = p.toInt().toByte()
}

// a `this(...)` that hands the parameter on as it is: constants in the table; one that computes with it: variables
enum class Chain(val x: Int) {
    A(PUBLISH, true),
    B(PUBLISH, WILL),
    C(WILL);

    constructor(a: Int, flag: Boolean) : this(a)

    constructor(a: Int, b: Int) : this(a or b)
}

// stored as `Any` and as a nullable value
enum class Boxed(val v: Any, val o: Int?, val l: Long?) {
    A(PUBLISH, WILL, WIDE),
    B(PREFIX, PUBLISH or WILL, null),
}

var calls = 0

fun next(label: String): Int {
    calls++
    println("next $label $calls")
    return calls
}

// P-355, P-359: the order and the single evaluation of the other arguments are unchanged
enum class Mixed(val a: Int, val b: Int) {
    X(next("x1"), PUBLISH),
    Y(PUBLISH or WILL, next("y2"));

    val at = calls
}

// a division keeps its place
enum class Ratio(val r: Int) {
    OK(10 / WILL),
}

fun main() {
    for (i in Id.entries) println("$i ${i.code} ${i.packets}")
    for (t in Text.entries) println("$t ${t.s} ${t.n} ${t.flag}")
    for (d in Derived.entries) println("$d ${d.twice} ${d.low}")
    println("${Chain.A.x} ${Chain.B.x} ${Chain.C.x}")
    for (b in Boxed.entries) println("$b ${b.v} ${b.o} ${b.l}")
    for (m in Mixed.entries) println("$m ${m.a} ${m.b} ${m.at}")
    println(Ratio.OK.r)
    try {
        println(10 / Limits.ZERO)
    } catch (e: ArithmeticException) {
        println(e.message)
    }
}
