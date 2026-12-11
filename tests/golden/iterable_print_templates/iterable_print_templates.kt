// P-214: println, print and string templates of an `Iterable` value (the Go interface rt.Iterable): a list in rt.SliceIterable prints `[a, b]`, a class
// of the program its toString, a WidenIterable view the toString of its source, and a null one `null` (fmt printed `<nil>`, a template was reported)
interface Shape {
    fun area(): Int
}

class Sq(val side: Int) : Shape {
    override fun area(): Int = side * side
    override fun toString(): String = "Sq($side)"
}

class ListIt<T>(private val items: List<T>) : Iterator<T> {
    private var at = 0
    override fun hasNext(): Boolean = at < items.size
    override fun next(): T = items[at++]
}

class Bag(private val items: MutableList<Sq>) : Iterable<Sq> {
    override fun iterator(): Iterator<Sq> = ListIt(items)
    fun add(s: Sq) { items.add(s) }
    override fun toString(): String = "Bag" + items
}

fun none(): Iterable<Int>? = null
fun some(): Iterable<Int>? = listOf(1, 2)
fun empty(): Iterable<Int> = listOf()
fun widened(xs: Iterable<Sq>?): Iterable<Shape>? = xs
fun maybeBag(present: Boolean): Bag? = if (present) Bag(mutableListOf(Sq(3))) else null
fun bagAsIterable(b: Bag?): Iterable<Sq>? = b
fun describe(xs: Iterable<Shape>?): String = "shapes=$xs"

fun main() {
    // println of a nullable Iterable: null, a list, a class, a view, a nil class pointer
    println(none())
    println(some())
    println(widened(null))
    println(widened(listOf(Sq(1))))
    println(bagAsIterable(maybeBag(false)))
    println(bagAsIterable(maybeBag(true)))
    print(none())
    print(" ")
    print(some())
    println()
    // println and templates of a non-null Iterable
    val shapes: Iterable<Shape> = listOf(Sq(1), Sq(2))
    println(shapes)
    println("$shapes")
    println("shapes: $shapes, none: ${none()}, some: ${some()}, empty: ${empty()}")
    println("concat " + shapes)
    val bag = Bag(mutableListOf(Sq(1)))
    val viewed: Iterable<Shape> = bag
    bag.add(Sq(2))
    println(viewed)
    println("viewed: $viewed")
    println(describe(null))
    println(describe(bag))
    println(describe(widened(listOf(Sq(4)))))
    val asAny: Any? = none()
    println("$asAny")
    var maybe: Iterable<Int>? = some()
    println("maybe=$maybe")
    maybe = null
    println("maybe=$maybe")
}
