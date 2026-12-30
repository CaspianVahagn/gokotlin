// P-831: `maxOf` / `minOf` of constants are Go's `max` / `min`, whose result is an untyped constant: a `Long` or `Float` one gets its type, also with `-3L`, wherever it goes.
const val ONE = 1L
const val HALF = 0.5f

class Limits(val low: Long = minOf(1L, -3L)) {
    val high = maxOf(ONE, -5L)
    var next: Long = maxOf(-1L, 7L)
}

data class Entry(val id: Long, val any: Any?)

val top = maxOf(1L, -3L)
val topFloat = minOf(-1.5f, 2.5f)

fun least(): Long = minOf(-8L, -9L)

fun next(x: Long = maxOf(-1L, -2L)) = x + 1L

fun sum(vararg xs: Long) = xs.sum()

fun <T> same(x: T): T = x

// the JVM stores the 0 of a call in the constructor, unlike a literal 0
open class Base { init { fill() }; open fun fill() {} }

class Filled : Base() {
    var called = minOf(0, 1)
    var literal = 0
    override fun fill() { called = 7; literal = 7 }
}

fun main() {
    val x: Long = maxOf(1L, -3L)
    println("x=${x}")
    val y = maxOf(1L, -3L)
    println(y * 3000000000L)
    var z = minOf(-1L, 2L)
    z += maxOf(5L, -5L)
    println(z)
    println("${Limits().low} ${Limits().high} ${Limits().next} $top $topFloat ${least()} ${next()}")
    println(sum(maxOf(1L, -3L), 2L, minOf(-1L, -1L)))
    val nullable: Long? = maxOf(1L, -3L)
    println(nullable == 1L)
    val any: Any = maxOf(1L, -3L)
    println("${any is Long} ${any is Int} ${same(maxOf(1L, -3L)) is Long} ${Entry(minOf(1L, -3L), maxOf(1L, -3L)).any is Long}")
    val picked = when (maxOf(-3L, 4000000000L)) {
        (listOf<Long>(10L).minOrNull() ?: 4000000000L) -> "ten"
        4000000000L -> "large"
        else -> "none"
    }
    println(picked)
    println(if (y > 5L) y else maxOf(-2L, 2L))
    println(listOf<Long>().firstOrNull() ?: maxOf(-1L, 2L))
    println(listOf(maxOf(1L, -3L), 4L).map { it * maxOf(-7L, 2L) })
    println(mapOf(maxOf(1L, -3L) to minOf(1L, -3L)))
    println(Pair(maxOf(1L, -3L), maxOf(-1.5f, HALF)))
    val each = { n: Long -> n + maxOf(-1L, 5L) }
    println(each(maxOf(1L, -2L)))
    println(try { minOf(-1L, 0L) } finally { })
    println("${maxOf(1L, -3L, 5L)} ${maxOf(1L, maxOf(-3L, 8L))} ${kotlin.math.min(-1L, 3L)}")
    println("${maxOf(1L, -3L).toInt()} ${maxOf(1, -3).toLong()} ${maxOf(300, 5).toByte()} ${maxOf(1, -3).toDouble()}")
    println("${maxOf(3.toShort(), 9.toShort())} ${maxOf(3u, 7u)} ${maxOf(-1.5f, 2f) / 3}")
    println("${Filled().called} ${Filled().literal}")
}
