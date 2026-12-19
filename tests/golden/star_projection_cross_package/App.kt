package app

import lib.Box
import lib.Err
import lib.Mark
import lib.Ok
import lib.Outer
import lib.Res
import lib.Shelf
import lib.peek

// P-391 (Q913): a star projection of a generic class of another package is its erased interface qualified with the package (`lib.BoxAny`)
class Books(val n: Int) : Shelf<Int>(n, "books") {
    override fun title(): String = "books " + n
}

class Star(val s: String) : Mark<String>(s) {
    override fun mark(): String = "star " + s
}

class Holder(val box: Box<*>, var last: Box<*>?)

fun label(b: Box<*>): String = b.describe() + "/" + b.label + "/" + b.get()

fun erase(b: Box<Int>): Box<*> = b

fun count(items: List<Box<*>>): Int {
    var n = 0
    for (b in items) if (b.get() != null) n++
    return n
}

fun test(x: Any): String =
    if (x is Box<*>) "box of " + x.describe() else "not a box"

fun kind(x: Any?): String = when (x) {
    is Box<*> -> "box " + x.label
    is Shelf<*> -> "shelf " + x.title()
    is Mark<*> -> "mark " + x.mark()
    null -> "null"
    else -> "other"
}

fun firstLabel(b: Box<*>?): String = b?.label ?: "none"

fun shelfTitle(s: Shelf<*>): String = s.title() + " / " + s.name + " / " + s.fetch()?.toString()

fun markOf(m: Mark<*>): String = m.mark() + " " + m.tag?.toString()

fun pairOf(p: Outer.Pair<*, *>): String = p.show() + " " + p.first

fun result(r: Res<*>): String = when (r) {
    is Ok<*> -> "value " + r.value + " / " + r.text()
    is Err -> "why " + r.why
}

fun main() {
    val ints = Box(41, "ints")
    val words = Box("hi", "words")
    println(label(ints))
    println(label(words))
    println(peek(ints))
    println(erase(ints).describe())
    println(count(listOf(ints, words, Box<String?>(null, "empty"))))
    println(test(ints))
    println(test("plain"))
    println(kind(words))
    println(kind(Books(2)))
    println(kind(Star("k")))
    println(kind(null))
    println(kind(3))
    println(firstLabel(words))
    println(firstLabel(null))
    val any: Any = words
    val star = any as Box<*>
    println(star.label)
    val three: Any = 3
    val maybe = three as? Box<*>
    println(maybe == null)
    val h = Holder(ints, null)
    h.last = words
    println(h.box.describe() + " " + h.last?.label)
    val shelves: List<Shelf<*>> = listOf(Shelf(true, "plain"), Books(3))
    for (s in shelves) println(shelfTitle(s))
    println(markOf(Star("x")))
    println(pairOf(Outer.Pair(1, "one")))
    println(result(Ok(7)) + "; " + result(Err("bad")))
}
