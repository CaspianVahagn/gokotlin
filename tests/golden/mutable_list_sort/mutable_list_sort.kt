// GK-012: MutableList.sort / sortDescending / sortBy / sortByDescending / sortWith sort in place
data class Item(val name: String, val rank: Int)

fun main() {
    val names = mutableListOf("pear", "apple", "fig")
    names.sort()
    println(names)
    names.sortDescending()
    println(names)

    val nums = mutableListOf(3, 1, 2, 3)
    nums.sortDescending()
    println(nums)
    nums.sort()
    println(nums)

    val items = mutableListOf(Item("b", 2), Item("a", 2), Item("c", 1))
    items.sortBy { it.rank }
    println(items)
    items.sortByDescending { it.rank }
    println(items)
    items.sortBy { it.name }
    println(items.map { it.name })

    val words = mutableListOf("ccc", "a", "bb")
    words.sortWith(compareBy { it.length })
    println(words)

    val empty = mutableListOf<Int>()
    empty.sort()
    println(empty)
}
