// P-542: constants look in Go as they do in Kotlin, with the bits that Kotlin computes.
const val LIMIT = 3.0
const val SLEEP_SPEED = 0.05
const val TENTH = 0.1
const val THIRD = 1.0 / 3.0
const val SUM = 0.1 + 0.2
const val F_TENTH = 0.1f
const val F_BIG = 16777216f
const val NOT = 0.0 / 0.0
const val NEG_ZERO = -0.0
const val INF = 1.0 / 0.0
const val TINY = 4.9e-324
const val WHOLE = 2.0
const val STEPS = 3
const val MANY = 5L
const val MASK = 0xFF
const val ZERO = 0
const val NAME = "n"
const val Z = 0.0
const val LIMIT2 = 3.0
const val HUGE = 1e300
const val F_NAN = 0f / 0f

fun clamp(v: Double) = if (v > LIMIT) LIMIT else v
fun slow(v: Double) = v * v < SLEEP_SPEED * SLEEP_SPEED
fun bits(d: Double) = d.toString()
fun bits(f: Float) = f.toString()

class Color(val rgb: Int)
fun colors(): List<Int> {
    val c = Color(rgb = 0xD8A25E)
    val u = 0xFFFFFFFFu
    val big = 0x7FFF_FFFF_FFFF_FFFFL
    val b: Byte = 0x7F
    return listOf(c.rgb, 0b1010, 1_000_000, -0x10, c.rgb and 0xFF, c.rgb shr 0x10, u.toInt() and 0x0F, (big shr 0x3E).toInt(), b.toInt(), 10, 0x0A + 1)
}

fun note(log: MutableList<String>, s: String): Int { log.add(s); return log.size }

class P(val log: MutableList<String>, val name: String) {
    var id = 0
    val made = note(log, "made")
    var hits = 0
    var ratio = 0.0
    var speed = LIMIT
    var label = ""
    var next: P? = null
    var on = true
    var level = 0x20
    val title = name
    val second = note(log, "second")
    var last = 9
    override fun toString() = "$id $made $hits $ratio $speed '$label' $next $on $level $title $second $last"
}

/** An initialiser that hands `this` on sees the field before its store. */
class Early(val log: MutableList<String>) {
    val first = look()
    var hits = 5
    val then = look()
    var zero = 1
    private fun look(): Int { log.add("hits=$hits zero=$zero"); zero = 7; return hits }
}

class Handed {
    val f = keep(this)
    var n = 4
}
var handed = -1
fun keep(h: Handed): Int { handed = h.n; h.n = 9; return 1 }

class Twice(log: MutableList<String>) {
    var n = 1
    val made = note(log, "twice")
    var m = 2
    init { n = 0; m = 0 }
    var k = 3
    init { k += n + m }
}

object Single {
    val made = seen()
    var hits = 6
}
fun seen(): Int = 1

open class Base { init { hook() }; open fun hook() {} }
class Derived : Base() {
    var n = 1
    var k = 3
    override fun hook() { n = 8; k = 8 }
}

class Meters(val v: Double)
val Number.m get() = Meters(toDouble())
fun Number.half() = toDouble() / 2
fun Number.twice() = toInt() + toInt()
private class Hidden(val v: Int)
private val Number.hidden get() = Hidden(toInt())
val Number.kind get() = if (this is Int) "int" else "other"
fun Number.sum(): Double { val d = toDouble(); return d + d }
val TOP = 12.m
class Grid(val w: Int) { val span = w.m.v }
fun pick(v: Double): String = when (v) { LIMIT -> "limit"; LIMIT2 -> "never"; TENTH -> "tenth"; NOT -> "nan"; Z -> "zero"; else -> "other" }
fun within(x: Double) = x >= TENTH && x <= LIMIT
fun withinInt(x: Int) = x in ZERO..STEPS && MASK in x..300
fun next(log: MutableList<String>): Int { log.add("next"); return 3 }

fun main() {
    println(clamp(4.0)); println(clamp(2.0)); println(slow(0.05)); println(slow(0.0499))
    println(bits(SLEEP_SPEED * SLEEP_SPEED)); println(bits(TENTH + 0.2)); println(bits(TENTH + TENTH + TENTH)); println(bits(THIRD * 3.0)); println(bits(SUM)); println(bits(SUM - 0.3))
    println(bits(F_TENTH * F_TENTH)); println(bits(F_TENTH + 0.2f)); println(bits(F_BIG + 1f)); println(bits(F_TENTH * 3.0)); println(bits(F_TENTH.toDouble())); println(bits(F_TENTH * F_TENTH * F_TENTH))
    println(NOT == NOT); println(NOT.isNaN()); println(F_NAN.isNaN()); println(1.0 / NEG_ZERO); println(bits(NEG_ZERO)); println(NEG_ZERO * 1.0); println(INF); println(-INF); println(bits(TINY)); println(TINY / 2.0)
    println(-LIMIT); println(-NEG_ZERO); println(LIMIT / WHOLE); println(7.0 % WHOLE); println(LIMIT.toInt()); println("$LIMIT $F_TENTH $NOT $NEG_ZERO")
    println(LIMIT / 0.0); println(0.0 / LIMIT)
    val any: Any = LIMIT; println(any is Double); val f: Any = F_TENTH; println(f is Float); println(listOf(LIMIT, TENTH)); val l = LIMIT; var w = WHOLE; w += 0.5; println(l * w)
    println(colors())
    var n = 0
    repeat(STEPS) { n += it }
    for (i in 0L until MANY) n += i.toInt()
    for (i in 1..STEPS) n += i
    for (i in STEPS downTo 1) n += i
    while (n < STEPS) n++
    println(n)
    val log = mutableListOf<String>()
    println(P(log, "p")); println(log)
    val e = Early(log); println("${e.first} ${e.hits} ${e.then} ${e.zero}"); println(log)
    val h = Handed(); println("${h.f} ${h.n} $handed")
    val t = Twice(log); println("${t.n} ${t.m} ${t.k} ${t.made}")
    println("${Single.made} ${Single.hits}")
    val d = Derived(); println("${d.n} ${d.k}")
    println(30.m.v); println(2.5f.m.v); println(3L.half()); println(next(log).m.v); println(next(log).twice()); println(log.size)
    val num: Number = 4; println(num.m.v); println(listOf<Number>(1, 2.5).map { it.half() })
    println(TOP.v); println(Grid(4).span); println(5.hidden.v); println(5.kind); println(5.sum()); println((next(log) + 1).m.v); println('a'.code.m.v); println(200.toByte().half())
    println(listOf(3.0, 0.1, 0.0, -0.0, 9.0, NOT).map(::pick)); println(within(0.1)); println(within(3.1)); println(withinInt(3)); println(withinInt(-1))
    println(TENTH * TENTH * 3.0 - 0.2 / TENTH); println(-Z); println(Z * -1.0); println(HUGE * HUGE); println(1.0 / HUGE / HUGE); println(TENTH.toFloat()); println(TENTH.toInt()); println(LIMIT.toLong()); println(HUGE.toInt() == Int.MAX_VALUE)
    val x = 7.5; println(x / Z); println(x * TENTH); println((x + SLEEP_SPEED) * 3); println("%.2f|%s".format(LIMIT, TENTH)); println(mapOf(LIMIT to "a", TENTH to "b")[0.1]); println(maxOf(LIMIT, x)); println(LIMIT.toString() + TENTH)
    println(TENTH == 0.1); println(TENTH + 0.2 == 0.3); println(F_TENTH.toDouble() == TENTH); println(LIMIT > WHOLE); println(F_TENTH / 3f); println(F_TENTH * TENTH); println(LIMIT * STEPS); println(TENTH * STEPS); println(LIMIT.compareTo(WHOLE)); println(LIMIT.hashCode() == 3.0.hashCode())
    println(MASK and 0x1F); println(ZERO); println(NAME)
}
