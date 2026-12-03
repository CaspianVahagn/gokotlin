// Smart casts and type tests (P-13): a comparison on a smart-cast Any (Q102), a nullable target (Q96), a test of a value of its own type (Q96),
// the contract of require / check (Q138), a discarded requireNotNull (Q137), a cast to a Pair (Q139), a companion intrinsic with a call argument (Q146)

class Box(val n: Int)

fun big(x: Any): String {
    if (x is Int && x > 2) return "big " + x
    if (x is Int && x < 0) return "negative"
    return "other"
}

fun orNull(x: Any?): String {
    val isBoxOrNull = x is Box?
    val asInt = x as? Int
    return isBoxOrNull.toString() + " " + (x !is Box?) + " " + asInt
}

fun cast(x: Any?): Int {
    val b = x as Box?
    return b?.n ?: -1
}

// a nullable Int given to Any? holds the value or null (Q103)
fun boxed(n: Int?): String {
    val a: Any? = n
    val b: Any = n ?: "none"
    return (a is Int).toString() + " " + b
}

fun own(n: Int): Boolean = n is Int

fun contracts(s: String?, t: String?): Int {
    require(s != null)
    check(t != null)
    requireNotNull(s)
    return s.length + t.length
}

fun pair(x: Any): Int {
    val p = x as Pair<Int, Int>
    return p.first + p.second
}

fun main() {
    println(big(5))
    println(big(-1))
    println(big("s"))
    println(orNull(null))
    println(orNull(Box(1)))
    println(orNull(7))
    println(orNull("s"))
    println(cast(null))
    println(cast(Box(4)))
    try {
        println(cast("s"))
    } catch (e: ClassCastException) {
        println("cce")
    }
    println(boxed(5))
    println(boxed(null))
    println(own(3))
    println(contracts("ab", "cde"))
    try {
        contracts(null, "x")
    } catch (e: IllegalArgumentException) {
        println("iae " + e.message)
    }
    println(pair(Pair(3, 4)))
    println(Result.failure<Int>(IllegalStateException("bad")).isFailure)
}
