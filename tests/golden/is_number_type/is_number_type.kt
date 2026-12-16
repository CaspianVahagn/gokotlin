// P-352: `is Number`, `!is Number`, `as Number`, `as? Number`, `as Number?` and Number's members. A `Number` is Go's `any` holding an int8, int16, int, int64,
// float32 or float64; `is Number` is a type switch case listing those types or `rt.IsNumber`, `n.toInt()` (...) `rt.NumberToInt(n)`, which converts by the
// dynamic type as the member of that class does. A Char, a String, a Boolean, an unsigned integer and null are no Number.

fun kind(x: Any?): String = when (x) {
    is String -> "string $x"
    is Number -> "number $x"
    is Char -> "char $x"
    null -> "null"
    else -> "other $x"
}

// a type switch: `is Number` next to other branches
fun kindSwitch(x: Any): String = when (x) {
    is String -> "string"
    is Number -> "number " + x.toInt()
    is Char -> "char"
    else -> "other"
}

// `is Int` before `is Number`: the Number case lists the other five types only
fun intFirst(x: Any): String = when (x) {
    is Int -> "int " + (x + 1)
    is Number -> "number " + x.toLong()
    else -> "not a number"
}

// the members on the smart-cast value
fun members(x: Any): String {
    if (x is Number) {
        return "" + x.toByte() + " " + x.toShort() + " " + x.toInt() + " " + x.toLong() + " " + x.toFloat() + " " + x.toDouble()
    }
    return "-"
}

fun notNumber(x: Any?): Boolean = x !is Number

fun nullableTest(x: Any?): Boolean = x is Number?

fun asNumber(x: Any?): Number = x as Number

fun safeNumber(x: Any?): Number? = x as? Number

fun nullableCast(x: Any?): Number? = x as Number?

// `Number` as a parameter type and in a list: an `any`
fun total(xs: List<Number>): Double {
    var sum = 0.0
    for (n in xs) sum += n.toDouble()
    return sum
}

fun describe(n: Number): String = when (n) {
    is Int -> "Int $n"
    is Long -> "Long $n"
    is Double -> "Double $n"
    else -> "other number $n"
}

fun orZero(n: Number?): Long = n?.toLong() ?: 0L

// a Number prints, compares and hashes as the value it holds
fun show(n: Number?, m: Number): String = "" + n + " " + m.toString() + " " + (n == m) + " " + (m == 3) + " " + (m == 3L) + " " + (m.hashCode() == 3.hashCode())

// a `Number` property of a data class: equals, hashCode and toString by the value it holds
data class Measure(val v: Number, val unit: String)

// a type parameter operand, and a type parameter bounded by Number
fun <T> isNumberT(t: T): Boolean = t is Number

fun <T : Number> twice(t: T): Double = t.toDouble() * 2

// a value whose static type is a primitive: the static types decide
fun primitives(i: Int, c: Char, d: Double?): String {
    val n: Number = i
    val m = d as? Number
    return "" + (i is Number) + " " + (c is Any) + " " + n.toInt() + " " + m + " " + (d is Number)
}

// the cast that a dominating `is Number` guarantees
fun guaranteed(x: Any): Int = if (x is Number) (x as Number).toInt() + 1 else -1

// `is Number` in a chain with another condition
fun bigNumber(x: Any): Boolean = x is Number && x.toDouble() > 100.0

// a Number from a constant of each type keeps the type of the constant
fun longNumber(): Number = 3L

class Holder(val n: Number = 2.5f)

fun sum(vararg ns: Number): String {
    val f: Number = 1.5f
    var out = "" + (f is Float) + (longNumber() is Long) + (Holder().n is Float)
    for (n in ns) out += " " + (n is Long)
    return out
}

// a Number result of branches of different types
fun pick(c: Boolean): Number = if (c) 1.5f else 2L

fun pickWhen(i: Int): Number? = when (i) {
    0 -> 1.toShort()
    1 -> 2L
    2 -> null
    else -> i
}

// narrowing inside a narrowing, and an enum and a value class over an Int, which are no Number
enum class Color { RED }

value class Meters(val v: Int)

fun nested(x: Any): String {
    if (x is Number) {
        if (x is Int) return "int " + (x * 2)
        if (x is Double) return "double " + (x / 2)
        return "number " + x.toShort()
    }
    return "no"
}

fun main() {
    println(sum(1L, 2, 3L))
    println("" + (pick(true) is Float) + (pick(false) is Long) + (pickWhen(0) is Short) + (pickWhen(1) is Long) + pickWhen(2) + (pickWhen(3) is Int))
    println(nested(4) + ", " + nested(5.0) + ", " + nested(6.toByte()) + ", " + nested(Color.RED) + ", " + nested(Meters(3)) + ", " + kind(Meters(3)) + ", " + kind(Color.RED))
    // explicit `listOf<Any?>`: Kotlin would infer `Comparable<*>?` for these elements, see Q-P352-1
    val values = listOf<Any?>(1.toByte(), 2.toShort(), 3, 4L, 5.5f, 6.5, 'c', "s", true, 7u, null)
    for (v in values) println(kind(v) + " / " + notNumber(v) + " " + nullableTest(v) + " " + safeNumber(v) + " " + isNumberT(v))
    for (v in values) if (v != null) print(kindSwitch(v) + "; ")
    println()
    println(intFirst(41))
    println(intFirst(41L))
    println(intFirst(2.5))
    println(intFirst("x"))
    println(members(300))
    println(members(70000L))
    println(members(-3.99))
    println(members(1e10))
    val zero = 0.0
    println(members(zero / zero))
    println(members(2.5f))
    println(members((-1).toByte()))
    println(members("no"))
    println(asNumber(8).toInt() + asNumber(9L).toInt())
    println(nullableCast(null))
    println(nullableCast(1.5))
    println(total(listOf(1, 2L, 0.5, 0.25f, 3.toShort())))
    println(describe(1) + ", " + describe(2L) + ", " + describe(3.0) + ", " + describe(4.0f))
    println(orZero(null) + orZero(5) + orZero(6.7))
    println(twice(21) + twice(0.25))
    val anyThree: Any = 3
    println("" + (anyThree == 3) + (anyThree == 3L) + (anyThree == 3.toShort()))
    println(show(null, 3))
    println(show(3, 3))
    println(show(3L, 3))
    println(show(2.0, 2.0f))
    println(Measure(2.5, "m"))
    println("" + (Measure(1, "m") == Measure(1, "m")) + (Measure(1, "m") == Measure(1L, "m")) + (Measure(1, "m").hashCode() == Measure(1, "m").hashCode()))
    val ns: List<Number> = listOf(1, 2L, 0.5f)
    println(ns)
    println(nullableCast(null))
    println(primitives(3, 'z', 1.5))
    println(primitives(4, 'y', null))
    println(guaranteed(9L) + guaranteed("x"))
    println("" + bigNumber(101) + bigNumber(99.5) + bigNumber("1000"))
    try {
        asNumber("x")
    } catch (e: ClassCastException) {
        println("ClassCastException " + e.message)
    }
    try {
        asNumber(null)
    } catch (e: NullPointerException) {
        println("NullPointerException " + e.message)
    }
    try {
        nullableCast('c')
    } catch (e: ClassCastException) {
        println("ClassCastException " + e.message)
    }
}
