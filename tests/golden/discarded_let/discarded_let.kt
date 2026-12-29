// P-830: a value that nothing takes, of every kind an expression can be: what it runs stays, the rest is no Go
enum class Op { A, B }

enum class Loud(val n: Int) { X(1) }

data class Point(val x: Int, val y: String)

fun t(n: Int): Int {
    println("t $n")
    return n
}

fun yes(b: Boolean): Boolean {
    println("yes $b")
    return b
}

fun main() {
    runCatching { 1 }.fold({ Op.A }, { Op.B }).let { 5 }
    (if (yes(true)) Op.A else Op.B).let { 5 }
    (if (yes(false)) Op.A else null)?.let { 5 }
    Op.A.let { 5 }
    Loud.X.n.let { 5 }
    Op.values().let { 5 }
    Op.entries.let { 5 }
    String::class.let { 5 }
    Point::x.let { 5 }
    ::t.let { 5 }
    arrayOf(t(1), 2).let { 5 }
    listOf(1, 2)[t(1)].let { 5 }
    (1 to t(2)).let { 5 }
    "x${t(3)}".let { 5 }
    (t(4) + 1).let { 5 }
    Unit.let { 5 }
    null.let { 5 }
    println(runCatching { listOf<Int>()[3].let { 5 } }.isFailure)
}
