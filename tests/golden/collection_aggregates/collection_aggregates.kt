fun main() {
    val xs = listOf(1, 2, 3)

    // reductions
    println(xs.fold(0) { acc, x -> acc + x })
    println(xs.fold(10) { acc, x -> acc * x })
    println(xs.reduce { acc, x -> acc + x })
    println(xs.sum())
    println(listOf(10000000000L, 5L).sum())
    println(listOf(0.5, 0.25).sum())
    println(xs.average())
    println(listOf(0.5, 0.25).average())
    println(xs.count())
    println(xs.count { it > 1 })

    // extremes
    println(xs.min())
    println(xs.max())
    println(xs.minBy { -it })
    println(xs.maxBy { -it })
    println(listOf("pear", "fig", "apple").max())

    // joinToString
    println(xs.joinToString(", "))
    println(xs.joinToString(separator = " | ", prefix = "<", postfix = ">"))
    println(xs.joinToString { "#" + it })
    println(listOf("a", "b").joinToString("-"))
}
