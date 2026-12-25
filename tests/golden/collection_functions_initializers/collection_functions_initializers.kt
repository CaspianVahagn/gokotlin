// P-497: ranges, sets and map views in the initializers of properties, in the arguments of enum entries and in default arguments
val squares = (1..4).map { it * it }
val inside = 3 in 1..4
val text = "${1..3}"
val biggest = mapOf("a" to 1, "b" to 2).values.max()
val some = setOf(4).firstOrNull() ?: 0
val lazily by lazy { (1..3).toList() }
val sum: () -> Int = { (1..3).sum() }
val found = run {
    val r = 1..4
    r.sum() + r.last
}

enum class Table(val cells: List<Int>, val total: Int) {
    SMALL((1..2).map { it }, (1..2).sum()),
    LARGE((1..4).toList(), setOf(5, 6).sumOf { it }),
}

class Grid(val width: Int) {
    val columns = (0 until width).toList()
    val cells: Int

    init {
        cells = (1..width).sumOf { it }
    }

    companion object {
        val DEFAULT = (1..2).map { Grid(it) }
    }
}

fun count(xs: List<Int>, limit: Int = xs.max(), below: Int = xs.count { it < limit }, range: Int = (1..limit).count { it > 1 }) = "$limit $below $range"

fun main() {
    println("$squares $inside $text $biggest $some $lazily ${sum()} $found")
    println(Table.entries.map { "${it.cells} ${it.total}" })
    val g = Grid(3)
    println("${g.columns} ${g.cells} ${Grid.DEFAULT.map { it.cells }}")
    println(count(listOf(1, 5, 3)))
    println(count(listOf(1, 5, 3), 4))
}
