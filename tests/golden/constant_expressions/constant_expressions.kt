// P-479 (Q1150, Q594): constant expressions that Go rejects, evaluates differently or cannot write. Go evaluates a constant expression exactly and
// refuses what does not fit; Kotlin wraps, rounds after each step and throws at run time. Where the two agree the expression stays as written.
import go.math.MaxInt64
import go.time.Second
import gokotlin.concurrent.seconds

const val MAX = 9223372036854775807L
const val MIN = -9223372036854775807L - 1L
const val BIG = 200
const val ZERO = 0
const val NEG = -1
const val ONE = 1
const val ONEL = 1L
const val SIXTY_FOUR = 64
const val K70 = 1 shl 70
const val TEXT = "abc"
const val DA = 0.1
const val DB = 0.2
const val DC = 0.3
const val DBIG = 1e300
const val INF = 1.0 / 0.0
const val NAN = 0.0 / 0.0
const val NEGATIVE_ZERO = -0.0
const val FA = 1.5f
const val UB: UByte = 200u
const val UL: ULong = 18446744073709551615uL

enum class Edge(val v: Long = MAX + 1, val b: Byte = BIG.toByte()) { FIRST, SECOND(MIN - 1) }

object Holder {
    val p = MAX + 1
    var q: Byte = BIG.toByte()
}

class Limits(val x: Long = -MIN) {
    companion object {
        val y = MAX * 3
        const val HALF: Byte = 100
    }
}

val top = MAX + 1
val topByte = (ONE * 200).toByte()

fun plusOne(a: Long = MAX + 1) = a

inline fun doubled(a: Long) = a * 2

fun overflow() {
    println(MAX + 1L)
    println(-MIN)
    println(MIN - 1)
    println(MAX * 2)
    println(MAX.inc())
    println(MIN.dec())
    println(MAX + 1 - 1)
    println(9223372036854775807L + 1L)
    println(MaxInt64 + 1)
    println(doubled(MAX))
    println(kotlin.math.abs(MIN))
    println(plusOne())
    println("${MAX + 1} ${-MIN}")
    var x = 5L
    x += MAX + 1
    println(x)
    var y = 1L
    y += MAX
    println(y)
    println(MAX + 1 < 0)
    val any: Any = MAX + 1
    println(any is Long)
    println(listOf(MAX + 1, 2L))
    println("${Edge.FIRST.v} ${Edge.FIRST.b} ${Edge.SECOND.v}")
    println("${Holder.p} ${Holder.q}")
    println("${Limits().x} ${Limits.y} ${(Limits.HALF + Limits.HALF).toByte()}")
    println("$top $topByte")
}

fun narrowing() {
    println(BIG.toByte())
    println(1000.0.toInt().toByte())
    println((127 + 1).toByte())
    println((BIG * 1000).toShort())
    println(NEG.toUInt() == UInt.MAX_VALUE.toUInt())
    println(NEG.toUByte())
    println(UB.toByte())
    println(UL.toLong())
    println((UB + UB).toString())
    println(UL * UL)
    val b = BIG.toByte()
    println(b)
}

fun zeroDivisors() {
    try { println(10 / ZERO) } catch (e: ArithmeticException) { println("by zero") }
    try { println(10 % ZERO) } catch (e: ArithmeticException) { println("by zero") }
    try { println(10 / (1 - 1)) } catch (e: ArithmeticException) { println("by zero") }
    try { println(10L / (ONEL - 1)) } catch (e: ArithmeticException) { println("by zero") }
    try { println(UL / 0u) } catch (e: ArithmeticException) { println("by zero") }
    try { println(Second / ZERO) } catch (e: ArithmeticException) { println("by zero") }
}

fun shifts() {
    println(1L shl 63)
    println(1L shl -1)
    println(1 shl 63)
    println(1 shl 64)
    println(1L shl 65)
    println(1L shl SIXTY_FOUR)
    println(1L shl (SIXTY_FOUR - 1))
    println(256L ushr 66)
    println(-1 shr 70)
    println(NEG ushr 1)
    println(ONE shl NEG)
    println(MAX shl ONE)
    println(K70)
}

fun floating() {
    println(DA + DB)
    println(DA + DB == DC)
    println(DA + DB + DC)
    println(DBIG * DBIG / DBIG)
    println(DBIG.toFloat())
    println(1e300.toFloat())
    println((DBIG * DBIG).toLong())
    println("$INF $NAN $NEGATIVE_ZERO ${INF > 1.0} ${1.0 / NEGATIVE_ZERO}")
    println(0.0 * -1.0)
    println(FA * 2)
}

fun labels() {
    val one = 1
    println(when (one) { ONE -> "a"; 1 -> "b"; else -> "c" })
    val two = 2L
    println(when (two) { ONEL -> "a"; 1L, 2L -> "b"; MAX -> "d"; MAX -> "e"; else -> "c" })
    println(when (two) { MAX + 1 -> 1; MIN -> 2; else -> 3 })
    println(mapOf(ONE to "a", 1 to "b"))
    println(setOf(ONE, 1, 2))
    println(mapOf(Edge.FIRST to 1, Edge.FIRST to 2).size)
    println(two in MIN..MAX + 1L)
}

fun ranges() {
    var n = 0
    for (i in MAX - 1..MAX) n++
    println(n)
    for (i in MIN + 2 downTo MIN) n++
    println(n)
    for (i in MAX - 5..MAX step 2L) n++
    println(n)
    for (i in 0L until MIN) n++
    println(n)
    (MAX - 1..MAX).forEach { n++ }
    println(n)
}

fun report(name: String, f: () -> Unit) {
    try {
        f()
        println("$name ran")
    } catch (e: IndexOutOfBoundsException) {
        println("$name out of bounds")
    } catch (e: RuntimeException) {
        println("$name failed")
    }
}

fun bounds() {
    val list = mutableListOf(1, 2, 3)
    val array = IntArray(3)
    val text = "hello"
    report("list get") { println(list[-1]) }
    report("list get const") { println(list[NEG]) }
    report("list set") { list[-1] = 2 }
    report("list removeAt") { list.removeAt(NEG) }
    report("array get") { println(array[-1]) }
    report("array set") { array[NEG] = 1 }
    report("array add") { array[-1] += 1 }
    report("IntArray") { println(IntArray(-1).size) }
    report("Array") { println(Array(NEG) { 0 }.size) }
    report("arrayOfNulls") { println(arrayOfNulls<Int>(NEG).size) }
    report("ArrayList") { println(ArrayList<Int>(NEG).size) }
    report("substring order") { println(text.substring(3, 1)) }
    report("substring negative") { println(text.substring(NEG)) }
    report("substring constant") { println(TEXT.substring(9)) }
    report("copyOfRange order") { println(array.copyOfRange(2, 1).size) }
    report("copyOfRange negative") { println(array.copyOfRange(-1, 1).size) }
    report("subList") { println(list.subList(NEG, 1)) }
    println(list)
}

fun goTypes() {
    println(Second * 2L)
    println(Second * MAX)
    println(MAX.seconds)
    println(9999999999.seconds)
}

fun main() {
    overflow()
    narrowing()
    zeroDivisors()
    shifts()
    floating()
    labels()
    ranges()
    bounds()
    goTypes()
}
