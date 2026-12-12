// P-244: reading a Map of values with a default or a null test is Go's `v, ok := m[k]`, no rt.Lookup box

data class Point(val x: Int, val y: Int)

fun stockOf(inventory: Map<String, Int>, sku: String): Int = inventory[sku] ?: 0

// a stored zero is not null
fun describe(inventory: Map<String, Int>, sku: String): String {
    val n = inventory[sku]
    return if (n != null) "$sku: $n" else "$sku: missing"
}

fun requireStock(inventory: Map<String, Int>, sku: String): Int = inventory[sku] ?: throw IllegalArgumentException("no $sku")

fun doubled(inventory: Map<String, Int>, sku: String): Int? = inventory[sku]?.let { it * 2 }

fun printIfPresent(inventory: Map<String, Int>, sku: String) {
    inventory[sku]?.let { println("present $sku=$it") }
}

fun hasEntry(inventory: Map<String, Int>, sku: String): String = if (inventory[sku] != null) "yes" else "no"

fun lacksEntry(inventory: Map<String, Int>, sku: String): String = if (inventory[sku] == null) "lacks" else "has"

// two lookups in one function: each has its own flag
fun total(a: Map<String, Int>, b: Map<String, Int>, k: String): Int = (a[k] ?: 1) * (b[k] ?: 10)

// a key that is a data class (its key struct)
fun at(grid: Map<Point, Char>, p: Point): Char = grid[p] ?: '.'

// a mutable map, the lookup after a change
fun counted(words: List<String>): Map<String, Int> {
    val counts = mutableMapOf<String, Int>()
    for (w in words) counts[w] = (counts[w] ?: 0) + 1
    return counts
}

// the V? escapes (passed on, returned): rt.Lookup stays
fun lookup(inventory: Map<String, Int>, sku: String): Int? = inventory[sku]

fun show(n: Int?) = println("show $n")

fun main() {
    val inventory = mapOf("apple" to 3, "pear" to 0)
    println(stockOf(inventory, "apple"))
    println(stockOf(inventory, "pear"))
    println(stockOf(inventory, "plum"))
    println(describe(inventory, "pear"))
    println(describe(inventory, "plum"))
    println(requireStock(inventory, "apple"))
    try {
        requireStock(inventory, "plum")
    } catch (e: IllegalArgumentException) {
        println("error: ${e.message}")
    }
    println(doubled(inventory, "apple"))
    println(doubled(inventory, "plum"))
    printIfPresent(inventory, "pear")
    printIfPresent(inventory, "plum")
    println(hasEntry(inventory, "pear") + " " + hasEntry(inventory, "plum"))
    println(lacksEntry(inventory, "pear") + " " + lacksEntry(inventory, "plum"))
    println(total(inventory, mapOf("apple" to 2), "apple"))
    println(total(inventory, mapOf("apple" to 2), "plum"))
    val grid = mapOf(Point(0, 0) to '#')
    println("" + at(grid, Point(0, 0)) + at(grid, Point(1, 0)))
    println(counted(listOf("a", "b", "a"))["a"])
    println(lookup(inventory, "pear"))
    show(inventory["apple"])
    show(inventory["plum"])
}
