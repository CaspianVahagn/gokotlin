fun name(n: Int): String {
    val s = when (n) {
        1 -> "one"
        2 -> "two"
        else -> "many"
    }
    return s
}

fun grade(score: Int): String {
    val g = when {
        score >= 90 -> "A"
        score >= 80 -> "B"
        score >= 70 -> "C"
        else -> "F"
    }
    return g
}

fun risky(n: Int): Int {
    val r = when (n) {
        0 -> return -1
        1 -> 10
        else -> 20
    }
    return r + 1
}

fun both(a: Boolean, b: Boolean): String {
    val x = when {
        a && b -> "both"
        a || b -> "one"
        else -> "none"
    }
    return x
}

fun label(n: Int) {
    // statement position: no temporary
    when {
        n < 0 -> println("neg")
        n == 0 -> println("zero")
        else -> println("pos")
    }
}

fun main() {
    println(name(1))
    println(name(2))
    println(name(3))
    println(grade(95))
    println(grade(85))
    println(grade(75))
    println(grade(10))
    println(risky(0))
    println(risky(1))
    println(risky(5))
    println(both(true, true))
    println(both(true, false))
    println(both(false, false))
    label(-1)
    label(0)
    label(1)
}
