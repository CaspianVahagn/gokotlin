fun render(xs: List<Int>): String {
    var s = "["
    for (i in 0 until xs.size) {
        if (i > 0) {
            s += ", "
        }
        s += xs[i]
    }
    return s + "]"
}

fun main() {
    val xs = listOf(3, -1, 4, 0, 5)

    // map, filter and the indexed forms
    println(render(xs.map { it * 2 }))
    println(render(xs.filter { it > 0 }))
    println(render(xs.filterNot { it > 0 }))
    println(render(xs.mapIndexed { i, x -> i * 10 + x }))

    // forEach and forEachIndexed; `return@forEach` skips one element
    xs.forEach { x ->
        if (x == 0) return@forEach
        println("nonzero " + x)
    }
    xs.forEachIndexed { i, x ->
        if (x < 0) println("negative at " + i)
    }

    // flatMap, flatten
    println(render(listOf(1, 2).flatMap { listOf(it, it * 10) }))
    println(render(listOf(listOf(1, 2), listOf(3)).flatten()))

    // distinct, reversed, take, drop, plus, minus
    println(render(listOf(1, 2, 1, 3, 2).distinct()))
    println(render(xs.reversed()))
    println(render(xs.take(2)))
    println(render(xs.drop(3)))
    println(render(xs.take(10)))
    println(render(xs.drop(10)))
    println(render(xs + 9))
    println(render(listOf(1, 2, 1) - 1))

    // sorting: the sort is stable (10, 21, 31 keep their order for equal keys)
    println(render(xs.sorted()))
    println(render(xs.sortedBy { it * -1 }))
    println(render(listOf(10, 21, 12, 31, 5).sortedBy { it % 10 }))
    println(render(listOf(10, 21, 12, 31, 5).sortedByDescending { it % 10 }))

    // chunked and windowed give lists of lists
    for (chunk in xs.chunked(2)) {
        println(render(chunk))
    }
    for (window in listOf(1, 2, 3, 4).windowed(3)) {
        println(render(window))
    }

    // groupBy, associateBy, associateWith, filterKeys
    val groups = xs.groupBy { if (it > 0) "pos" else "non" }
    println("pos " + render(groups.getValue("pos")))
    println("non " + render(groups.getValue("non")))
    val byLast = listOf(10, 21, 32).associateBy { it % 10 }
    println("" + byLast.getValue(1) + " " + byLast.size)
    val squares = listOf(1, 2, 3).associateWith { it * it }
    println(squares.getValue(3))
    println(mapOf(1 to 10, 2 to 20, 3 to 30).filterKeys { it > 1 }.size)

    // empty input gives an empty list
    println(render(emptyList<Int>().map { it + 1 }))
    println(render(emptyList<Int>().filter { it > 0 }))
}
