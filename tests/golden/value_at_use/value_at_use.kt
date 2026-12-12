// P-242: an `if` / `when` used as a value is built where the value is used: `return` in each branch, the real variable assigned in each branch

fun log(s: String): Int {
    println("log $s")
    return s.length
}

// return
fun sign(x: Int): String {
    return if (x < 0) "neg" else if (x == 0) "zero" else "pos"
}

// expression body
fun parity(x: Int) = if (x % 2 == 0) "even" else "odd"

// val
fun grade(score: Int): Char {
    val g = when {
        score >= 90 -> 'A'
        score >= 80 -> 'B'
        else -> 'C'
    }
    return g
}

// var assignment, including a branch that keeps the old value
fun clamp(xs: List<Int>): Int {
    var best = 0
    for (x in xs) {
        best = if (x > best) x else best
    }
    var label = "none"
    label = if (best > 5) "big" else "small"
    println(label)
    return best
}

// nested: an `if` in a branch of a `when`
fun nested(a: Int, b: Int): String = when {
    a > 0 -> if (b > 0) "both" else "a only"
    b > 0 -> "b only"
    else -> "neither"
}

// a `when` on constants: a switch with a return in every case
fun dayName(d: Int): String = when (d) {
    1 -> "Mon"
    2 -> "Tue"
    3, 4 -> "mid"
    else -> "later"
}

sealed interface Shape
class Circle(val r: Int) : Shape
class Square(val side: Int) : Shape

// exhaustive over a sealed type: the type switch returns in every case
fun area(s: Shape): Int = when (s) {
    is Circle -> 3 * s.r * s.r
    is Square -> s.side * s.side
}

// the exhaustive `when` inside a branch keeps its value in a variable
fun areaOrZero(s: Shape?): Int = if (s == null) 0 else when (s) {
    is Circle -> 3 * s.r * s.r
    is Square -> s.side * s.side
}

// smart casts inside the branches
fun describe(x: Any): String = when (x) {
    is String -> "string of " + x.length
    is Int -> "int " + (x + 1)
    else -> "other"
}

// evaluation order: conditions and values run in source order, each once
fun ordered(n: Int): Int = if (log("cond") > n) log("then") else log("else") + log("more")

// the same name in two sibling blocks: the else keeps its block
fun siblings(c: Boolean): Int {
    if (c) {
        val y = 1
        return y
    } else {
        val y = 2
        println(y)
    }
    val y = 3
    return y
}

// an assignment whose `try` has a `finally` that reads the variable: the old value is seen there
fun tryAssign(): Int {
    var x = 1
    x = try { log("body") } finally { println("finally sees $x") }
    return x
}

// a branch that is Unit in an `Any` value
fun anyValue(c: Boolean): Any = if (c) println("unit branch") else 1

fun nameOf(k: Int): String? = if (k == 1) "ann" else null

fun countOf(k: Int): Int? = if (k == 1) 21 else null

// the value of an elvis whose other side jumps, as a receiver and as an operand: the non-null value, no temporary
fun shout(k: Int): String? {
    val up = (nameOf(k) ?: return null).uppercase()
    return up + "!"
}

fun twice(k: Int): Int = (countOf(k) ?: return -1) * 2

fun main() {
    println(sign(-3)); println(sign(0)); println(sign(4))
    println(parity(3)); println(parity(8))
    println(grade(95)); println(grade(85)); println(grade(10))
    println(clamp(listOf(3, 9, 2)))
    println(clamp(listOf(1, 2)))
    println(nested(1, 1)); println(nested(1, 0)); println(nested(0, 1)); println(nested(0, 0))
    println(dayName(1)); println(dayName(4)); println(dayName(9))
    println(area(Circle(2))); println(area(Square(3)))
    println(areaOrZero(null)); println(areaOrZero(Square(2)))
    println(describe("abc")); println(describe(41)); println(describe(2.5))
    println(ordered(0)); println(ordered(10))
    println(siblings(true)); println(siblings(false))
    println(tryAssign())
    println(anyValue(false))
    println(shout(1)); println(shout(2))
    println(twice(1)); println(twice(2))
}
