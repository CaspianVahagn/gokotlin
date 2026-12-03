// P-18 (Q11, ADR-0024): a data class of comparable fields (numbers, strings, Boolean, Char, enums, value classes, nested data classes) is a Map / Set key,
// compared by value like its equals; a plain class is a key by identity. Map order is random (Q197): the output is read through sorted lists.
enum class Color { RED, GREEN }

value class Id(val n: Int)

data class Point(val x: Int, val y: Int)

data class Cell(val at: Point, val color: Color, val tag: String, val id: Id, val on: Boolean)

class Node(val name: String)

fun main() {
    val grid = mutableMapOf(Point(1, 2) to "a", Point(3, 4) to "b")
    println(grid[Point(1, 2)])
    println(grid[Point(9, 9)])
    grid[Point(1, 2)] = "again"
    grid[Point(5, 6)] = "c"
    println(grid.size)
    println(grid.containsKey(Point(3, 4)))
    println(grid.containsKey(Point(4, 3)))
    println(grid.getOrDefault(Point(0, 0), "none"))
    println(grid.getValue(Point(5, 6)))
    grid.remove(Point(3, 4))
    println(grid.size)
    for ((p, v) in grid.entries.sortedBy { it.key.x }) println("$p=$v")
    println(grid.keys.toList().sortedBy { it.x })
    println(grid.values.sorted())
    var total = 0
    for (k in grid.keys) total += k.x * 10 + k.y
    println(total)
    for ((k, v) in grid) total += k.y + v.length
    println(total)
    println(grid.filter { it.key.x > 1 }.size)
    println(mapOf(Point(1, 1) to 1) == mapOf(Point(1, 1) to 1))
    println(mapOf(Point(1, 1) to 1) == mapOf(Point(1, 2) to 1))

    val seen = mutableSetOf<Point>()
    println(seen.add(Point(1, 1)))
    println(seen.add(Point(1, 1)))
    println(seen.add(Point(2, 2)))
    println(Point(2, 2) in seen)
    println(Point(3, 3) in seen)
    println(seen.size)
    println(seen.remove(Point(1, 1)))
    println(seen.toList())
    println(setOf(Point(0, 0), Point(0, 0), Point(0, 1)).size)

    val points = listOf(Point(1, 1), Point(2, 2), Point(1, 1))
    println(points.toSet().size)
    println(points.distinct())

    val cells = listOf(
        Cell(Point(0, 0), Color.RED, "a", Id(1), true),
        Cell(Point(0, 0), Color.GREEN, "b", Id(2), false),
        Cell(Point(1, 0), Color.RED, "c", Id(3), true),
    )
    val byPoint = cells.groupBy { it.at }
    println(byPoint.size)
    println(byPoint[Point(0, 0)]?.size)
    println(byPoint[Point(1, 0)]?.map { it.tag })
    val byCell = cells.associateBy { it.copy(tag = "x") }
    println(byCell.size)
    println(byCell.containsKey(Cell(Point(1, 0), Color.RED, "x", Id(3), true)))
    println(byCell.containsKey(Cell(Point(1, 0), Color.RED, "x", Id(3), false)))
    val colorCells = cells.associateWith { it.tag }
    println(colorCells[Cell(Point(0, 0), Color.GREEN, "b", Id(2), false)])
    println(colorCells.keys.map { it.color }.sortedBy { it.ordinal })
    println(cells.map { it.at }.toSet().size)

    val a = Node("a")
    val b = Node("a")
    val owners = mutableMapOf(a to 1)
    owners[b] = 2
    owners[a] = 3
    println(owners.size)
    println(owners[a])
    println(owners[b])
    println(owners.containsKey(Node("a")))

    // a Pair or Triple of comparable components is a key as well (rt.PairKey / rt.TripleKey)
    val cells2 = mutableMapOf(Pair(0, 0) to 'a', Pair(1, 0) to 'b')
    cells2[Pair(0, 1)] = 'c'
    cells2[Pair(0, 0)] = 'z'
    println(cells2.size)
    println(cells2.getOrDefault(Pair(1, 0), '?'))
    println(cells2.getOrDefault(Pair(5, 5), '?'))
    println(Pair(0, 1) in cells2.keys)
    println(cells2.containsKey(Pair(9, 9)))
    for ((p, c) in cells2.entries.sortedBy { it.key.first * 10 + it.key.second }) println("${p.first},${p.second}=$c")
    var sum = 0
    for (p in cells2.keys) sum += p.first + p.second
    println(sum)
    val triples = setOf(Triple(1, "a", true), Triple(1, "a", true), Triple(2, "a", true))
    println(triples.size)
    println(Triple(2, "a", true) in triples)
    println(listOf(1 to 2, 1 to 2, 3 to 4).toSet().size)
}
