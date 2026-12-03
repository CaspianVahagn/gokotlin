// P-06: the terminal operations of a Sequence read it with plain Go loops (ADR-0023).
data class Item(val name: String, val price: Int)

fun main() {
    val numbers = sequenceOf(4, 8, 15, 16, 23, 42)
    println(numbers.toList())
    println(numbers.toSet().size)
    val copy = numbers.toMutableList()
    copy.add(0)
    println(copy)
    println(numbers.count())
    println(numbers.count { it % 2 == 0 })
    println(numbers.sum())
    println(numbers.average())
    println(numbers.sumOf { it * 2 })
    println(numbers.sumOf { it.toDouble() / 2 })
    println(sequenceOf(1L, 2L).sum())
    println(sequenceOf(0.5, 0.25).sum())
    println(numbers.first())
    println(numbers.first { it > 15 })
    println(numbers.firstOrNull { it > 100 })
    println(numbers.firstOrNull())
    println(emptySequence<String>().firstOrNull())
    println(numbers.find { it % 5 == 0 })
    println(numbers.last())
    println(numbers.lastOrNull())
    println(numbers.elementAt(2))
    println(numbers.elementAtOrNull(10))
    println(numbers.any())
    println(numbers.any { it > 40 })
    println(numbers.all { it > 3 })
    println(numbers.none { it > 40 })
    println(emptySequence<Int>().none())
    println(numbers.contains(15))
    println(15 in numbers)
    println(numbers.max())
    println(numbers.min())
    println(numbers.maxOrNull())
    println(emptySequence<Int>().minOrNull())
    println(numbers.fold(0) { acc, x -> acc * 2 + x })
    println(numbers.fold("") { acc, x -> acc + x })
    println(numbers.reduce { a, b -> a - b })
    println(numbers.joinToString())
    println(numbers.take(3).joinToString(separator = "-", prefix = "<", postfix = ">"))
    println(numbers.joinToString(", ") { "#$it" })
    numbers.take(2).forEach { print("[$it]") }
    println()
    numbers.take(3).forEachIndexed { i, x -> print("$i:$x ") }
    println()

    // objects, strings and nullable results
    val items = sequenceOf(Item("pen", 3), Item("book", 12), Item("lamp", 30))
    println(items.map { it.name }.toList())
    println(items.filter { it.price > 5 }.map { it.name.uppercase() }.toList())
    println(items.sumOf { it.price })
    println(items.first { it.price > 10 })
    println(items.firstOrNull { it.name == "cup" })
    println(items.sortedBy { -it.price }.map { it.name }.toList())
    println(sequenceOf("b", "c", "a").sorted().joinToString(""))
    println(sequenceOf("x", "y").map { it + it }.toSet())

    // failures are Kotlin's exceptions
    try {
        emptySequence<Int>().first()
    } catch (e: NoSuchElementException) {
        println(e.message)
    }
    try {
        numbers.elementAt(9)
    } catch (e: IndexOutOfBoundsException) {
        println(e.message)
    }
    try {
        emptySequence<Int>().reduce { a, b -> a + b }
    } catch (e: UnsupportedOperationException) {
        println(e.message)
    }
    try {
        numbers.take(-1)
    } catch (e: IllegalArgumentException) {
        println(e.message)
    }
}
