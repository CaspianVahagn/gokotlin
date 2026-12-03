// P-06: a Sequence as a parameter, a field and a nullable result, an Iterable class and a user extension on Sequence.
class Bag(val items: List<Int>) : Iterable<Int> {
    override fun iterator(): Iterator<Int> = object : Iterator<Int> {
        var i = 0
        override fun hasNext(): Boolean = i < items.size
        override fun next(): Int = items[i++]
    }
}

class Holder(val seq: Sequence<String>) {
    fun shout(): List<String> = seq.map { it.uppercase() }.toList()
}

fun maybe(flag: Boolean): Sequence<Int>? = if (flag) sequenceOf(1) else null

fun main() {
    val explicit: Sequence<Int> = sequenceOf(1, 2, 3)
    println(explicit.sum())
    println(Holder(sequenceOf("a", "b")).shout())
    println(maybe(true)?.toList())
    println(maybe(false)?.toList())
    println(Bag(listOf(4, 5)).asSequence().map { it + 1 }.toList())
    val words = listOf("apple", "bob", "cat")
    println(words.asSequence().filter { it.length == 3 }.map { it.length }.sum())
    var total = 0L
    for (i in (1L..4L).asSequence()) total += i
    println(total)
    val lens = words.asSequence().map { it.length }
    println(lens.max())
    println(sequenceOf(1.5, 0.5).sorted().toList())
    println(sequenceOf(1, 2, 3, 4).windowedSum())
}

fun Sequence<Int>.windowedSum(): Int = this.chunked(2).map { it.sum() }.max()
