// P-425 (Q1080, eva EV-011): a `for` over a collection literal whose elements need a temporary (`xs[0]`, `rows[0].id` read before a later
// element runs code) and a nested collection literal. The collection of a Go `range` loop is evaluated once, before the loop: its temporaries
// precede the loop (they were put inside it, where the loop variables are read, and the loop ranged over `true`).

class Note(val lines: List<String>) {
    override fun toString() = "Note(${lines.joinToString(",")})"
}

class Row(val id: Int, val name: String)

// the shape of the eva app's test (EV-011): nullable elements, an object, constructors with a list argument
sealed interface Overlay
object Help : Overlay { override fun toString() = "Help" }
data class Detail(val pid: Int) : Overlay
data class Notice(val title: String, val lines: List<String>) : Overlay

class Proc(val pid: Int)
class Line(val proc: Proc)
class App(var rows: List<Line>)

var ticks = 0

val firsts = listOf(3, 4)

// a top-level initializer: the loop and its temporary land in the package initializer
val joined: String = run {
    var acc = ""
    for (o in listOf<Any>(firsts[0], Note(listOf("top")))) acc += "$o;"
    acc
}

fun tick(s: String): String {
    ticks++
    println("tick $s")
    return s
}

fun bump(ys: MutableList<Int>): Int {
    ys[0] = ys[0] + 10
    return ys[0]
}

fun main() {
    // the repro of the ticket
    val xs = listOf(7)
    for (o in listOf<Any>(xs[0], Note(listOf("a")))) println(o)

    // a property of an element as the first element
    val rows = listOf(Row(1, "one"), Row(2, "two"))
    for (o in listOf<Any>(rows[0].id, Note(listOf(rows[1].name)))) println(o)

    // a nested map literal
    for (o in listOf<Any>(xs[0], mapOf("k" to listOf(1, 2)))) println(o)
    // a map literal as the collection (a Go map has no order: the lines are sorted)
    val seen = mutableListOf<String>()
    for ((k, v) in mapOf<String, Any>("a" to xs[0], "b" to Note(listOf("b")))) seen += "$k=$v"
    println(seen.sorted())

    // a set literal (no order either: summed), an array literal
    var sum = 0
    for (n in setOf(xs[0], Note(listOf("c", "c")).lines.size)) sum += n
    println("set sum $sum")
    for (o in arrayOf<Any>(xs[0], Note(listOf("d")))) println(o)

    // withIndex, forEachIndexed and forEach over the literal
    for ((i, o) in listOf<Any>(xs[0], Note(listOf("e"))).withIndex()) println("$i: $o")
    listOf<Any>(xs[0], Note(listOf("f"))).forEachIndexed { i, o -> println("$i. $o") }
    listOf<Any>(xs[0], Note(listOf("g"))).forEach { println(it) }

    // the collection is evaluated once, in Kotlin's order, before the body
    for (o in listOf<Any>(tick("a"), Note(listOf(tick("b"))))) println("body $o")
    println("ticks $ticks")

    // an element read before a later element changes it: Kotlin reads first
    val ys = mutableListOf(1, 2)
    for (o in listOf<Any>(ys[0], bump(ys))) println(o)

    // a nested loop: the temporary of the inner literal reads the outer loop variable, it is made per outer iteration
    for (r in rows) {
        for (o in listOf<Any>(r.id, Note(listOf(r.name)))) println("${r.id} -> $o")
    }

    // break and continue of a labeled loop over the literal
    outer@ for (o in listOf<Any>(xs[0], Note(listOf("h")), "end")) {
        for (n in 1..3) {
            if (n == 2) continue@outer
            if (o == "end") break@outer
            println("$o $n")
        }
    }

    // a while loop over a literal re-evaluates its condition every iteration
    var i = 0
    ticks = 0
    while (i < listOf<Any>(xs[i % 1], Note(listOf(tick("w")))).size) i++
    println("while $i ticks $ticks")

    // a sequence literal
    for (o in sequenceOf<Any>(xs[0], Note(listOf("s")))) println(o)

    // destructured pairs, a loop in a branch, a loop in a lambda, a loop in an initializer
    for ((a, b) in listOf(xs[0] to Note(listOf("p")), rows[1].id to Note(listOf("q")))) println("$a/$b")
    if (xs.size == 1) {
        for (o in listOf<Any>(xs[0], Note(listOf("if")))) println("if $o")
    }
    val sizes = listOf(1, 2).map { n ->
        var c = 0
        for (o in listOf<Any>(xs[0], Note(listOf("map$n")))) c++
        c + n
    }
    println(sizes)
    println(joined)

    val app = App(listOf(Line(Proc(42))))
    for (o in listOf<Overlay?>(null, Help, Detail(app.rows[0].proc.pid), Notice("T", listOf("a")))) println(o ?: "none")
}
