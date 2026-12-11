// P-209: an interface of the program that extends Iterable<T> (or Iterator<T>) embeds rt.Iterable[T] (rt.Iterator[T]) in its Go interface: a value of it is
// iterated, given where an Iterable is expected, and viewed with rt.WidenIterable as an Iterable of a wider element type; an abstract class that leaves
// iterator() to its subclasses has the method in its interface as well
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

interface Squares : Iterable<Sq>

class SqBag(private val items: List<Sq>) : Squares {
    override fun iterator(): Iterator<Sq> = ListIt(items)
}

// a subinterface, one that declares iterator() again, one with a default iterator(), a generic one, a sealed one
interface MoreSquares : Squares {
    fun count(): Int
}

class More(private val items: List<Sq>) : MoreSquares {
    override fun iterator(): Iterator<Sq> = ListIt(items)
    override fun count(): Int = items.size
}

interface Declared : Iterable<Sq> {
    override fun iterator(): Iterator<Sq>
}

class DeclaredBag(private val items: List<Sq>) : Declared {
    override fun iterator(): Iterator<Sq> = ListIt(items)
}

interface Counted : Iterable<Int> {
    val n: Int
    override fun iterator(): Iterator<Int> = ListIt((1..n).toList())
}

class Three : Counted {
    override val n: Int = 3
}

interface Generic<T> : Iterable<T>

class GenBag<T>(private val xs: List<T>) : Generic<T> {
    override fun iterator(): Iterator<T> = ListIt(xs)
}

sealed interface Pile : Iterable<Sq>

class OnePile(private val s: Sq) : Pile {
    override fun iterator(): Iterator<Sq> = ListIt(listOf(s))
}

// an interface that extends Iterator
interface Cursor : Iterator<Sq> {
    fun position(): Int
}

class Cur(private val items: List<Sq>) : Cursor {
    private var at = 0
    override fun position(): Int = at
    override fun hasNext(): Boolean = at < items.size
    override fun next(): Sq = items[at++]
}

// an abstract class that implements Iterable and leaves iterator() to its subclasses
abstract class Shapes : Iterable<Shape> {
    fun first(): Shape = iterator().next()
}

class Two : Shapes() {
    override fun iterator(): Iterator<Shape> = ListIt<Shape>(listOf(Sq(5), Sq(6)))
}

fun total(shapes: Iterable<Shape>): Int {
    var sum = 0
    for (s in shapes) sum += s.area()
    return sum
}

fun sum(xs: Iterable<Int>): Int {
    var s = 0
    for (x in xs) s += x
    return s
}

fun fromSquares(s: Squares): Iterable<Shape> = s

fun maybeSquares(s: Squares?): Iterable<Shape>? = s

fun later(f: () -> Squares): () -> Iterable<Shape> = f

fun <T : Shape> generic(g: Generic<T>): Iterable<Shape> = g

fun main() {
    val squares: Squares = SqBag(listOf(Sq(1), Sq(2)))
    // the ticket's forms: a for loop, an Iterable of the same elements, an Iterable of a wider element type
    for (s in squares) println(s)
    val i: Iterable<Sq> = squares
    for (s in i) println(s.area())
    println(total(fromSquares(squares)))
    println(total(squares))
    println(squares.iterator().hasNext())
    // nullable, a function result, a generic function
    println(maybeSquares(null) == null)
    println(maybeSquares(squares)?.let { total(it) })
    println(total(later { squares }()))
    println(total(generic(GenBag(listOf(Sq(3))))))
    // the other interfaces
    val more: MoreSquares = More(listOf(Sq(8)))
    println(total(more))
    println(more.count())
    for (x in more) println(x)
    val declared: Declared = DeclaredBag(listOf(Sq(9)))
    println(total(declared))
    val counted: Counted = Three()
    println(sum(counted))
    for (x in counted) println(x)
    val g: Generic<Sq> = GenBag(listOf(Sq(7)))
    println(total(g))
    for (x in g) println(x)
    val pile: Pile = OnePile(Sq(4))
    println(total(pile))
    // an Iterator interface
    val c: Cursor = Cur(listOf(Sq(3)))
    println(c.position())
    while (c.hasNext()) println(c.next())
    println(c.position())
    val it2: Iterator<Sq> = Cur(listOf(Sq(4)))
    println(it2.next())
    // an abstract class
    val sh: Shapes = Two()
    println(sh.first())
    println(total(sh))
    for (x in sh) println(x)
    // type tests see the object behind the view
    val any: Any = squares
    println(any is Squares)
    val back: Iterable<Shape> = fromSquares(squares)
    println(back is Squares)
    println(back is MoreSquares)
    println((back as? Squares)?.iterator()?.next())
}
