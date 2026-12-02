// Q69: the array constructors with an initializer, arrayOfNulls, copyOf, copyOfRange, fill, contentEquals, contentToString and toList.
class Item(val name: String) {
    override fun equals(other: Any?): Boolean = other is Item && other.name == name
    override fun hashCode(): Int = name.hashCode()
    override fun toString(): String = "Item($name)"
}

fun main() {
    val squares = IntArray(5) { it * it }
    println(squares.contentToString())
    val names = Array(3) { i -> "n$i" }
    println(names.contentToString())
    val flags = BooleanArray(3) { it % 2 == 0 }
    println(flags.contentToString())

    val copy = squares.copyOf()
    copy[0] = 100
    println(squares[0])
    println(copy[0])
    println(squares.copyOf(7).contentToString())
    println(squares.copyOf(2).contentToString())
    println(squares.copyOfRange(1, 4).contentToString())
    println(names.copyOfRange(1, 3).contentToString())

    val filled = IntArray(4)
    filled.fill(7)
    println(filled.contentToString())
    filled.fill(0, 1, 3)
    println(filled.contentToString())

    println(squares.contentEquals(intArrayOf(0, 1, 4, 9, 16)))
    println(squares.contentEquals(copy))
    println(arrayOf(Item("a"), Item("b")).contentEquals(arrayOf(Item("a"), Item("b"))))
    println(doubleArrayOf(1.5, 2.0).contentEquals(doubleArrayOf(1.5, 2.0)))

    val list = squares.toList()
    println(list)
    println(list.size)
    println(names.toList())

    val slots = arrayOfNulls<String>(2)
    slots[0] = "x"
    println(slots[0])
    println(slots[1])
    println(slots.size)
}
