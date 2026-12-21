// P-440: range values outside a plain function body: property initialisers, init blocks, loops, inline functions
fun size(tag: String, n: Int): Int {
    println("size $tag")
    return n
}

val top = (0 until size("top", 4)).last
val topEmpty = (size("empty", 3)..1).isEmpty()

class Grid(val w: Int) {
    val lastColumn = (0 until w).last
    val cells: Int

    init {
        val rows = 1..size("rows", 3)
        cells = rows.count() * w
    }
}

inline fun span(n: Int, block: (Int) -> Unit) {
    val r = n downTo 1 step 2
    block(r.last)
    for (i in r) block(i)
}

// a bound read only in a branch that an inlined constant decides: the dropped copy keeps the bound's effect, no unused temporary
inline fun lastIf(flag: Boolean, n: Int) {
    val r = 0 until size("lastIf", n)
    if (flag) println(r.last)
}

fun main() {
    println("$top $topEmpty")
    val g = Grid(4)
    println("${g.lastColumn} ${g.cells}")

    // a do-while condition sees the val of its body
    var k = 0
    do {
        val window = k..k + 2
        print("${window.last} ")
        k++
    } while (!window.isEmpty() && window.last < 5)
    println()

    span(7) { print("$it ") }
    println()

    // the overflow guard of a for loop over a val with a constant end (Q44) stays
    val big = Long.MAX_VALUE - 2..Long.MAX_VALUE
    var seen = 0
    for (i in big) seen++
    println("$seen ${big.count()} ${big.last == Long.MAX_VALUE}")

    // a when subject that is a range value read only by first / last
    when (val w = 3..9 step 2) {
        else -> println("${w.first} ${w.last}")
    }

    // Long downTo with a non-constant bound
    val from = 10L
    val ld = from downTo 1L step 3
    println("${ld.last} ${ld.count()} ${ld.step} ${ld.isEmpty()}")
    // bounds that are constant expressions, not literals: the Long call keeps its Go type
    val nearMax = Long.MAX_VALUE - 10..Long.MAX_VALUE step 3
    println("${nearMax.last} ${nearMax.count()}")

    lastIf(false, 3)
    lastIf(true, 3)
}
