// P-06: nothing runs until a terminal operation pulls, the elements go through the chain one at a time, and an infinite sequence ends with take (ADR-0023).
fun source(name: String): Sequence<Int> = generateSequence(1) { it + 1 }.onEach { println("$name produced $it") }

fun main() {
    // building the chain prints nothing
    val chain = source("src")
        .map { println("  map $it"); it * 10 }
        .filter { println("  filter $it"); it % 20 == 0 }
    println("chain built")

    // each element goes through the whole chain before the next one is produced; take(2) does not ask for a third
    println(chain.take(2).toList())

    // a sequence is run again by each terminal operation
    println(chain.first())
    println(chain.first())

    // a terminal operation that stops early leaves the rest of the source alone
    println(source("any").any { it == 2 })
    println(source("find").map { it * it }.find { it > 5 })
    println(source("first").elementAt(1))

    // takeWhile ends the infinite sequence at the first miss, drop skips the head only
    println(source("tw").takeWhile { it < 3 }.toList())
    println(source("dr").drop(2).take(1).toList())

    // take(0) never touches the source
    println(source("zero").take(0).toList())

    // for loops pull one element per round, break stops the source
    for (x in source("loop")) {
        println("body $x")
        if (x == 2) break
    }

    // a lazy sequence built from a list sees the list when it is iterated
    val xs = mutableListOf(1, 2)
    val view = xs.asSequence().map { it * 2 }
    xs.add(3)
    println(view.toList())

    // zip and chunked pull both sources in step
    println(source("a").zip(source("b").map { it * 100 }).take(2).toList())
    println(source("chunk").chunked(2).take(1).toList())

    // sorted collects the source when it is iterated, then hands the elements out in order
    val sorted = sequenceOf(3, 1, 2).onEach { println("collect $it") }.sorted()
    println("sorted built")
    println(sorted.first())

    // generateSequence { } is consumed once
    var n = 0
    val once = generateSequence { if (n < 2) ++n else null }
    println(once.toList())
    try {
        println(once.toList())
    } catch (e: IllegalStateException) {
        println(e.message)
    }
}
