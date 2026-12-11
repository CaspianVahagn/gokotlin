// P-197: a copy of a list (`toList()`, `toMutableList()`, `ArrayList(xs)`) is one clone of the slice, not a copy loop; the copy has its own backing array
import go.encoding.json.marshal
import go.path.filepath.glob

interface Shape {
    fun area(): Int
}

class Square(val side: Int) : Shape {
    override fun area(): Int = side * side
}

class Inventory(val items: List<Int>) {
    fun snapshot(): List<Int> = items.toList()
}

fun copyParameter(p: List<String>): MutableList<String> {
    val c = p.toMutableList()
    c.add("added")
    return c
}

fun <T> duplicate(xs: List<T>): List<T> = xs.toList() + xs.toList()

class Holder<T>(val items: List<T?>) {
    fun copy(): List<T?> = items.toList()
    fun mutable(): MutableList<T?> = items.toMutableList()
}

class Bag {
    val stuff: MutableList<Int> = mutableListOf(1)
    fun snapshot(): List<Int> = stuff.toList()
}

fun grow(list: MutableList<Int>) {
    list.add(list.size)
}

fun main() {
    // a local list: the copies are new slices
    val xs = listOf(1, 2, 3)
    val copy = xs.toList()
    val mutable = xs.toMutableList()
    mutable.add(4)
    mutable[0] = 10
    println(xs)
    println(copy)
    println(mutable)

    // a parameter, the result of the copy goes on (a boxed list)
    val names = listOf("a", "b")
    val more = copyParameter(names)
    more.add("c")
    println(names)
    println(more)

    // a property
    val inventory = Inventory(listOf(5, 6))
    val items = inventory.items.toMutableList()
    items.removeAt(0)
    println(inventory.items)
    println(items)
    println(inventory.snapshot() == inventory.items)

    // a boxed local list: the copy does not see a later change of the original, the original does not see one of the copy
    val shared = mutableListOf(1, 2)
    grow(shared)
    val frozen = shared.toList()
    val thawed = shared.toMutableList()
    grow(shared)
    thawed.add(99)
    println(shared)
    println(frozen)
    println(thawed)

    // a private local MutableList as the receiver
    val local = mutableListOf("x")
    local.add("y")
    val localCopy = local.toList()
    local.add("z")
    println(localCopy)
    println(local)

    // an empty list
    val empty = emptyList<Int>()
    val emptyCopy = empty.toList()
    val emptyMutable = empty.toMutableList()
    println(emptyCopy.isEmpty())
    println(emptyCopy.size)
    println(emptyCopy == empty)
    println(emptyCopy)
    emptyMutable.add(1)
    println(emptyMutable)
    println(empty)

    // a nil slice from Go (filepath.Glob finds nothing): the copy is an empty list, not null
    val none = glob("/gokotlin-p197-no-such-dir/*")
    val noneCopy: List<String>? = none.toList()
    println(noneCopy == null)
    println(noneCopy)
    println(String(marshal(none.toList())))
    println(String(marshal(none.toMutableList())))
    println(String(marshal(empty.toList())))

    // a Collection receiver, a generic function, ArrayList(xs), nullable elements, a nullable receiver
    val ages = mapOf("ann" to 31)
    println(ages.values.toList())
    println(duplicate(listOf('q')))
    val list = ArrayList(xs)
    list.add(7)
    println(list)
    println(xs)
    val maybe = listOf(1, null, 3)
    val maybeCopy = maybe.toMutableList()
    maybeCopy[1] = 2
    println(maybe)
    println(maybeCopy)
    val absent: List<Int>? = if (xs.size > 5) xs else null
    println(absent?.toList())
    println(xs.takeIf { it.isNotEmpty() }?.toMutableList())

    // a wider element type: the copy holds the elements as the wider type
    val squares = listOf(Square(2), Square(3))
    val shapes: List<Shape> = squares.toList()
    val explicit = squares.toList<Shape>()
    val widened = squares.toMutableList<Shape>()
    widened.add(Square(1))
    println(shapes.sumOf { it.area() })
    println(explicit.sumOf { it.area() })
    println(widened.sumOf { it.area() })
    println(squares.size)

    // a generic class with nullable elements, a MutableList property (a boxed field), a shallow copy of a list of lists, ArrayList of map values
    val holder = Holder<Int?>(listOf(1, null))
    val held = holder.mutable()
    held.add(3)
    println(holder.copy())
    println(held)
    val bag = Bag()
    val snap = bag.snapshot()
    bag.stuff.add(2)
    println(snap)
    println(bag.stuff)
    val nested = listOf(mutableListOf(1), mutableListOf(2))
    val nestedCopy = nested.toList()
    nestedCopy[0].add(10)
    println(nested)
    println(ArrayList(ages.values))
}
