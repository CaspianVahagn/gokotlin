// P-208: a class of the user's code that implements `Iterable<Sq>`, used where an `Iterable<Shape>` is expected: Go's `*Bag` is no `rt.Iterable[Shape]`
// (the method `Iterator()` returns an `rt.Iterator[*Sq]`), so it is wrapped in `rt.WidenIterable`, a view that widens each element as it is read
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
    fun count(): Int = items.size
    override fun toString(): String = "Bag$items"
}

// a generic class of the program, and a subclass of an iterable class
class Box<T>(private val items: List<T>) : Iterable<T> {
    override fun iterator(): Iterator<T> = ListIt(items)
}

open class Base(private val items: List<Sq>) : Iterable<Sq> {
    override fun iterator(): Iterator<Sq> = ListIt(items)
}

class Derived : Base(listOf(Sq(5)))

class Numbers(private val xs: List<Int>) : Iterable<Int> {
    override fun iterator(): Iterator<Int> = ListIt(xs)
}

// an interface of the program that extends Iterable<Sq> (P-209): its Go interface embeds rt.Iterable[*Sq]
interface Squares : Iterable<Sq>

class SqList(private val items: List<Sq>) : Squares {
    override fun iterator(): Iterator<Sq> = ListIt(items)
}

fun total(shapes: Iterable<Shape>): Int {
    var sum = 0
    for (s in shapes) sum += s.area()
    return sum
}

fun asShapes(b: Bag): Iterable<Shape> = b

fun maybeShapes(b: Bag?): Iterable<Shape>? = b

fun shapesOf(f: () -> Bag): () -> Iterable<Shape> = f

fun nullableShapesOf(f: () -> Bag?): () -> Iterable<Shape>? = f

fun consumer(f: (Iterable<Shape>) -> Int): (Bag) -> Int = f

fun anyOf(n: Numbers): Iterable<Any> = n

fun boxesOf(n: Numbers): Iterable<Int?> = n

fun <T : Shape> generic(b: Box<T>): Iterable<Shape> = b

fun fromSquares(s: Squares): Iterable<Shape> = s

fun pairOf(b: Bag): Pair<Iterable<Shape>, Int> = Pair(b, 1)

fun widenPair(p: Pair<Bag, Int>): Pair<Iterable<Shape>, Int> = p

// a list of a type parameter `T : Shape` (or `T : Any`) as a list of the bound: rt.WidenList converts every `T`, also inside a function type
fun <T : Shape> listsLater(g: () -> List<T>): () -> List<Shape> = g
fun <T : Shape> iterableLater(g: () -> List<T>): () -> Iterable<Shape> = g
fun <T : Shape> single(xs: List<T>): List<Shape> = xs
fun <T : Shape> mutables(xs: MutableList<T>): List<Shape> = xs
fun <T : Shape> asIterable(xs: List<T>): Iterable<Shape> = xs
fun <T : Any> anys(xs: List<T>): List<Any> = xs

fun inspect(shapes: Iterable<Shape>) {
    println(shapes is Bag)
    println(shapes !is Derived)
    println((shapes as? Bag)?.count())
    if (shapes is Bag) println("narrowed ${shapes.count()}")
    when (shapes) {
        is Derived -> println("derived")
        is Bag -> println("bag of ${shapes.count()}")
        else -> println("other")
    }
    try {
        println((shapes as Bag).count())
    } catch (e: ClassCastException) {
        println("ClassCastException")
    }
}

fun main() {
    val bag = Bag(mutableListOf(Sq(1), Sq(2)))
    // the ticket's two forms
    println(total(asShapes(bag)))
    println(total(shapesOf { bag }()))
    // a view, not a copy: an element added later is seen, and every loop asks the class for a new iterator
    val shapes = asShapes(bag)
    bag.add(Sq(3))
    println(total(shapes))
    println(total(shapes))
    // an argument, a local, a reassigned var
    println(total(bag))
    val local: Iterable<Shape> = bag
    var v: Iterable<Shape> = Derived()
    println(total(v))
    v = bag
    println(total(v))
    // Kotlin smart casts `v` to Bag after the assignment: the cast sees the class behind the view
    v.add(Sq(4))
    println(total(v))
    println(total(local))
    // toString and equality stay the class's
    val seen: Any = shapes
    println(seen)
    println("$seen")
    println(shapes == bag)
    println(bag == shapes)
    // a type test or cast of the Iterable to the class sees the class (rt.Unview)
    inspect(shapes)
    inspect(asShapes(Bag(mutableListOf())))
    inspect(Derived())
    // nullable: null stays null
    println(maybeShapes(null) == null)
    println(maybeShapes(bag)?.let { total(it) })
    println(nullableShapesOf { null }() == null)
    println(nullableShapesOf { bag }()?.let { total(it) })
    // a parameter of a function type (contravariant)
    println(consumer { total(it) }(bag))
    // a generic class, a subclass, an interface of the program
    println(total(Box(listOf(Sq(4)))))
    println(total(generic(Box(listOf(Sq(6))))))
    println(total(Derived()))
    val squares: Squares = SqList(listOf(Sq(7), Sq(8)))
    println(total(fromSquares(squares)))
    println(total(squares))
    val base: Base = Derived()
    println(total(base))
    // element types of other Go types: Int as Any, Int as Int? (a box)
    for (x in anyOf(Numbers(listOf(7, 8)))) println(x is Int)
    for (x in boxesOf(Numbers(listOf(9)))) println(x)
    // a tuple component
    println(total(pairOf(bag).first))
    println(total(widenPair(Pair(bag, 2)).first))
    // a lambda result, an if branch
    val make: () -> Iterable<Shape> = { bag }
    println(total(make()))
    val chosen: Iterable<Shape> = if (bag.count() > 1) bag else listOf()
    println(total(chosen))
    // lists of a type parameter
    println(listsLater { listOf(Sq(2), Sq(3)) }().sumOf { it.area() })
    println(total(iterableLater { listOf(Sq(2)) }()))
    println(single(listOf(Sq(1), Sq(1))).size)
    val ms = mutableListOf(Sq(7))
    println(mutables(ms)[0].area())
    println(total(asIterable(listOf(Sq(3)))))
    println(anys(listOf(1, 2)).filter { it is Int }.size)
    // a list of such classes as a list of Iterables
    val lists: List<Iterable<Shape>> = listOf(bag, Derived())
    println(lists.sumOf { total(it) })
}
