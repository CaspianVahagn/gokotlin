fun sign(x: Int): String {
    return when {
        x < 0 -> "negative"
        x == 0 -> "zero"
        else -> "positive"
    }
}

// no subject: an if chain even when every condition is an equality
fun equalities(x: Int): String {
    return when {
        x == 1 -> "one"
        x == 2 -> "two"
        else -> "other"
    }
}

fun both(a: Boolean, b: Boolean): String {
    when {
        a && b -> return "both"
        a || b -> return "one"
    }
    return "none"
}

fun inRange(x: Int, lo: Int, hi: Int): Boolean {
    return x in lo..hi
}

fun outside(x: Int): Boolean = x !in 0 until 10

fun main() {
    println(sign(-4))
    println(sign(0))
    println(sign(8))
    println(equalities(1))
    println(equalities(2))
    println(equalities(3))
    println(both(true, true))
    println(both(false, true))
    println(both(false, false))
    println(inRange(3, 1, 5))
    println(inRange(7, 1, 5))
    println(outside(10))
    println(outside(9))
}
