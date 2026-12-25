// P-497 (ADR-0064): one body per collection function: the exception of an empty source, early exit without another step, evaluation order, `return` and labels, and the
// extension of the program that wins over the stdlib's
class Countdown(val from: Int) : Iterable<Int> {
    override fun iterator(): Iterator<Int> = object : Iterator<Int> {
        var left = from
        override fun hasNext() = left > 0
        override fun next(): Int {
            print("<$left>")
            return left--
        }
    }
}

fun attempt(name: String, f: () -> Any?) {
    try {
        println("$name = ${f()}")
    } catch (e: NoSuchElementException) {
        println("$name: no such element")
    } catch (e: IllegalArgumentException) {
        println("$name: illegal argument")
    } catch (e: IndexOutOfBoundsException) {
        println("$name: index out of bounds")
    } catch (e: UnsupportedOperationException) {
        println("$name: unsupported operation")
    }
}

fun bound(n: Int): Int {
    print("bound $n, ")
    return n
}

fun firstBig(s: Set<Int>): Int {
    s.forEach { if (it > 1) return it }
    return -1
}

fun Set<Int>.partition(n: Int): String = "the program's partition $n"

fun Set<Int>.max(): String = "the program's max"

fun main() {
    val none = emptySet<Int>()
    attempt("first") { none.first() }
    attempt("last") { none.last() }
    attempt("single") { none.single() }
    attempt("single of two") { setOf(1, 2).single() }
    attempt("first with a predicate") { setOf(1, 2).first { it > 5 } }
    attempt("single with a predicate") { setOf(1, 2).single { it > 0 } }
    attempt("reduce") { none.reduce { a, b -> a + b } }
    attempt("minOf") { none.minOf { it } }
    attempt("maxBy") { none.maxBy { it } }
    attempt("min") { none.min() }
    attempt("elementAt") { none.elementAt(0) }
    attempt("elementAt -1") { setOf(1).elementAt(-1) }
    attempt("take -1") { setOf(1).take(-1) }
    attempt("chunked 0") { setOf(1).chunked(0) }
    attempt("first of an empty range") { (5..1).first() }
    attempt("last of an empty range") { (1 downTo 5 step 2).last() }
    attempt("max of an empty range") { (5..1).max() }
    println(listOf(none.firstOrNull(), none.lastOrNull(), none.minOrNull(), none.maxByOrNull { it }, none.reduceOrNull { a, b -> a + b }))
    println(none.average().isNaN())

    val c = Countdown(5)
    println(c.first())
    println(c.take(2))
    println(c.take(0))
    println(c.any())
    println(c.any { it < 4 })
    println(c.all { it > 4 })
    println(c.elementAt(1))
    println(c.find { it == 3 })
    println(c.indexOf(4))
    println(c.contains(4))
    println(c.takeWhile { it > 3 })
    println(c.zip(listOf("a", "b")))
    println(listOf(7, 8).zip(c))
    println(c.withIndex().first())
    println(c.drop(3))

    println((bound(1)..bound(3)).fold(0) { a, x -> a * 10 + x })
    println((bound(1)..bound(9) step 4).last())
    println((bound(3) downTo bound(1)).toList())
    println(bound(2) in bound(1)..bound(3))

    println(firstBig(setOf(1, 2)))
    println(setOf(1, 2).partition(3))
    println(setOf(1).max())
    val seen = mutableListOf<Int>()
    outer@ for (x in 1..3) {
        (1..3).forEach { y ->
            if (y == 2) return@forEach
            if (x == 2) continue@outer
            seen += x * 10 + y
        }
    }
    println(seen)
    (1..4).forEachIndexed { i, x ->
        if (i == 1) return@forEachIndexed
        print("$i:$x ")
    }
    println()
}
