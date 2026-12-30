// P-855: a property outside of a class whose initializer is an `if`, a `when`, an elvis or a `try` that gives a Pair or a Triple
interface Shape

class Square(val side: Int) : Shape {
    override fun toString() = "Square($side)"
}

fun one() = 1

val i = one()
val pair = i to "a"
val some: Pair<Int, String>? = if (i == 1) pair else null
val none: Pair<Int, String>? = if (i == 2) pair else null
val notNull = if (i == 1) pair else 2 to "z"
val literals = if (i == 1) i to "x" else i + 1 to "z"
val byWhen: Pair<Int, String>? = when (i) {
    0 -> null
    1 -> pair
    else -> 2 to "b"
}
val elvis = none ?: (7 to "e")
val elvisNull = none ?: some
val triple: Triple<Int, String, Shape>? = if (i == 1) Triple(1, "t", Square(2)) else null
val noTriple: Triple<Int, String, Shape>? = if (i == 2) Triple(1, "t", Square(2)) else null
val square: Pair<Square, Int>? = if (i == 1) Pair(Square(3), 1) else null
val noSquare: Pair<Square, Int>? = if (i == 2) Pair(Square(3), 1) else null
val wider: Pair<Shape, Any>? = if (i == 1) Square(4) to 5 else null
val entry: Map.Entry<Int, String>? = if (i == 1) mapOf(1 to "m").entries.first() else null
val noEntry: Map.Entry<Int, String>? = if (i == 2) mapOf(1 to "m").entries.first() else null
val indexed: IndexedValue<String>? = if (i == 1) listOf("q").withIndex().first() else null
val noIndexed: IndexedValue<String>? = if (i == 2) IndexedValue(1, "q") else null
val tried: Pair<Int, String>? = try {
    if (i == 1) error("no pair")
    pair
} catch (e: IllegalStateException) {
    null
}
val inlined = run {
    val n = one()
    if (n > 1) null else n to "r"
}
var changed: Pair<Int, String>? = if (i == 1) pair else null

class Host {
    companion object {
        val some: Pair<Int, String>? = if (one() == 1) one() to "c" else null
        var none: Triple<Int, Int, Int>? = when (one()) {
            1 -> null
            else -> Triple(1, 2, 3)
        }
    }

    val member: Pair<Int, String>? = if (one() == 1) one() to "m" else null
}

object Single {
    val some: Pair<Int, String>? = if (one() == 1) one() to "o" else null
}

enum class Kind(val p: Pair<Int, String>?) {
    A(if (one() == 1) one() to "e" else null),
    B(null),
}

fun first(p: Pair<Int, String>?) = p?.first ?: -1

fun main() {
    println("$some $none $notNull $literals $byWhen $elvis $elvisNull")
    println("$triple $noTriple $square $noSquare $wider")
    println("$entry $noEntry $indexed $noIndexed $tried $inlined")
    println("${Host.some} ${Host.none} ${Host().member} ${Single.some} ${Kind.A.p} ${Kind.B.p}")
    println("${some == pair} ${none == null} ${first(some)} ${first(none)} ${triple?.third} ${square?.first} ${elvisNull!!.second}")
    changed = changed?.copy(second = "n")
    println(changed)
    changed = null
    println(changed)
    val (n, s) = notNull
    println("$n $s")
}
