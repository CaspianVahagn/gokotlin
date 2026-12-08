class Item(val name: String, val size: Int) {
    companion object : Comparator<Item> {
        override fun compare(a: Item, b: Item): Int = a.size - b.size
    }
}

fun main() {
    val items = listOf(Item("b", 2), Item("a", 2), Item("c", 1))
    val bySize = items.sortedWith(compareBy { it.size })
    println(bySize.map { it.name })
    val both = items.sortedWith(compareBy<Item> { it.size }.thenBy { it.name })
    println(both.map { it.name })
    val desc = items.sortedWith(compareByDescending<Item> { it.size }.thenByDescending { it.name })
    println(desc.map { it.name })
    println(items.sortedWith(Item).map { it.name })
    println(items.sortedWith(compareBy<Item> { it.size }.reversed()).map { it.name })
    val m = items.toMutableList()
    m.sortWith(compareBy { it.name })
    println(m.map { it.name })
}
