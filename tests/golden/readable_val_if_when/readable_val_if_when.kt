// P-141 (Q485): `val x: T? = if / when` assigns x in the branches, no result temporary.
fun pick(n: Int): String? = if (n > 0) "positive" else null

fun main() {
    val n = 3
    val a: String? = if (n > 2) "big" else null
    val b: String? = when {
        n == 1 -> "one"
        n == 3 -> "three"
        else -> null
    }
    val c: Int? = if (n < 0) 1 else null
    var d: String? = if (n > 0) pick(n) else "none"
    d = (d ?: "") + "!"
    val e = if (n > 1) "yes" else "no"
    val f: String? = when (n) {
        1 -> "x"
        else -> null
    }
    val fn = { f }
    println("$a $b $c $d $e ${fn()}")
}
