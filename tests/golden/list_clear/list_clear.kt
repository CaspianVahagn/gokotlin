// P-477: clear() zeroes the elements that hold a pointer, so that the list does not keep them alive, and keeps the capacity.
class Item(val name: String) {
    override fun toString(): String = name
}

enum class Color { RED, GREEN }

class Holder {
    val items = mutableListOf<Item>()
    var numbers = mutableListOf<Int>()
}

class Box(val holder: Holder)

private var made = 0

private fun drop(items: MutableList<Item>) {
    items.clear()
}

private fun held(h: Holder): MutableList<Item> {
    made++
    return h.items
}

private fun <T> empty(xs: MutableList<T>) {
    xs.clear()
}

fun main() {
    val classes = mutableListOf(Item("a"), Item("b"))
    classes.clear()
    classes.add(Item("c"))
    println(classes)

    val strings = mutableListOf("a", "b")
    strings.clear()
    println(strings.size)

    val ints = mutableListOf(1, 2, 3)
    ints.clear()
    ints.add(4)
    println(ints)

    val doubles = mutableListOf(1.5)
    doubles.clear()
    val flags = mutableListOf(true)
    flags.clear()
    val chars = mutableListOf('a')
    chars.clear()
    val colors = mutableListOf(Color.RED)
    colors.clear()
    println("$doubles $flags $chars $colors")

    val nullable = mutableListOf<Int?>(1, null)
    nullable.clear()
    println(nullable)

    val h = Holder()
    h.items.add(Item("p"))
    h.numbers.add(1)
    drop(h.items)
    h.numbers.clear()
    println("${h.items} ${h.numbers}")

    val box = Box(h)
    box.holder.items.add(Item("q"))
    box.holder.items.clear()
    println(h.items.size)

    // the receiver is evaluated once
    h.items.add(Item("r"))
    held(h).clear()
    println("$made ${h.items.size}")

    empty(strings)
    empty(ints)
    println("$strings $ints")
}
