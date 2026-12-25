// P-511: a `Sequence` of narrower elements where a `Sequence` of a wider type is expected: a lazy adapter, the source evaluated once
interface Shape { fun area(): Int }
class Sq(val side: Int) : Shape { override fun area() = side * side; override fun toString() = "Sq($side)" }

fun show(xs: Sequence<Any>) = println(xs.take(3).toList())
fun total(xs: Sequence<Shape>): Int = xs.take(3).sumOf { it.area() }
fun maybe(xs: Sequence<Any?>?) = println(xs?.toList())

var made = 0
fun numbers(): Sequence<Int> {
    made++
    return generateSequence(1) { println("  next $it"); it + 1 }
}

fun widened(): Sequence<Any> = numbers()

class Holder(var items: Sequence<Any>)

fun <T> generic(xs: Sequence<T>): Sequence<Any?> = xs

fun main() {
    show(numbers())
    println("made $made")
    val ints = numbers().take(2)
    val any: Sequence<Any> = ints
    println(any.toList())
    println(any.first())
    val h = Holder(sequenceOf("a", "b"))
    println(h.items.toList())
    h.items = ints
    println(h.items.first())
    println(widened().take(2).toList())
    println(total(generateSequence { Sq(2) }))
    val squares: Sequence<Sq> = sequenceOf(Sq(1), Sq(2))
    println(total(squares))
    val opt: Sequence<Int?> = ints
    println(opt.toList())
    val boxes: Sequence<Int?> = sequenceOf(1, null)
    maybe(boxes)
    var none: Sequence<Int>? = null
    maybe(none)
    none = sequenceOf(7)
    maybe(none)
    val nested: Sequence<List<Any>> = sequenceOf(listOf(1, 2), listOf(3))
    println(nested.toList())
    val lists: Sequence<List<Int>> = sequenceOf(listOf(4))
    val wide: Sequence<List<Any>> = lists
    println(wide.toList())
    println(generic(sequenceOf(1, 2)).toList())
    var source = sequenceOf(1)
    val kept: Sequence<Any> = source
    source = sequenceOf(2)
    println(kept.toList())
    println(source.toList())
    val pair: Pair<Sequence<Any>, Int> = sequenceOf(5) to 1
    println(pair.first.toList())
    val pairs: Pair<Sequence<Int>, Int> = sequenceOf(6) to 2
    val widePair: Pair<Sequence<Any>, Int> = pairs
    println(widePair.first.toList())
    val make: () -> Sequence<Int> = { sequenceOf(8) }
    val makeAny: () -> Sequence<Any> = make
    println(makeAny().toList())
    for (x in widened()) {
        if (x == 3) break
        println(x)
    }
}
