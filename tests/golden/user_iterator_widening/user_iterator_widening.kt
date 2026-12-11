// P-213: a class of the program that implements Iterator<Sq> (also a generic one, an interface that extends Iterator<Sq>, or a stdlib Iterator<Sq> / Iterator<T>)
// where an Iterator<Shape> is expected is the view rt.WidenIterator[Shape, *Sq]: its state is the iterator's, each next() is widened when it is read, null stays
// null. As a result, an argument, a local, a reassigned var, an if branch, a lambda result, a function type (result and parameter), a tuple component and
// an element of a list literal.
interface Shape {
    fun area(): Int
}

class Sq(val side: Int) : Shape {
    override fun area(): Int = side * side
    override fun toString(): String = "Sq($side)"
}

class Circle(val r: Int) : Shape {
    override fun area(): Int = 3 * r * r
    override fun toString(): String = "Circle($r)"
}

class ListIt<T>(private val items: List<T>) : Iterator<T> {
    private var at = 0
    override fun hasNext(): Boolean = at < items.size
    override fun next(): T = items[at++]
}

class SqIt(private val n: Int) : Iterator<Sq> {
    private var at = 0
    override fun hasNext(): Boolean = at < n
    override fun next(): Sq = Sq(++at)
    override fun toString(): String = "SqIt($at/$n)"
}

class Ints(private val n: Int) : Iterator<Int> {
    private var at = 0
    override fun hasNext(): Boolean = at < n
    override fun next(): Int = ++at
}

interface Cursor : Iterator<Sq> {
    fun position(): Int
}

class Cur(private val items: List<Sq>) : Cursor {
    private var at = 0
    override fun position(): Int = at
    override fun hasNext(): Boolean = at < items.size
    override fun next(): Sq = items[at++]
}

// the ticket's form: an Iterable<Shape> whose iterator() returns a ListIt<Sq>
abstract class Shapes : Iterable<Shape>

class Two : Shapes() {
    override fun iterator(): Iterator<Shape> = ListIt(listOf(Sq(5), Sq(6)))
}

fun sum(it: Iterator<Shape>): Int {
    var s = 0
    while (it.hasNext()) s += it.next().area()
    return s
}

fun all(it: Iterator<Shape>?): String {
    if (it == null) return "none"
    val parts = mutableListOf<String>()
    while (it.hasNext()) parts.add(it.next().toString())
    return parts.joinToString(", ", "[", "]")
}

fun maybe(n: Int): SqIt? = if (n > 0) SqIt(n) else null

fun <T : Shape> firstOf(it: Iterator<T>): Shape {
    val w: Iterator<Shape> = it
    return w.next()
}

fun <T : Shape> wrap(xs: List<T>): Iterator<Shape> = ListIt(xs)

fun pick(flag: Boolean): Iterator<Shape> = if (flag) SqIt(1) else ListIt(listOf(Circle(1)))

fun <A, B> widenPair(p: Pair<A, B>): Pair<A, B> = p

fun main() {
    for (s in Two()) println(s)
    println(Two().iterator().next())
    // an argument: a class, a generic class, a stdlib Iterator<Sq>, an interface that extends Iterator<Sq>
    println(sum(SqIt(2)))
    println(sum(ListIt(listOf(Sq(3)))))
    val i: Iterator<Sq> = SqIt(2)
    println(sum(i))
    println(all(Cur(listOf(Sq(7), Sq(8)))))
    // a local view shares the state of the iterator
    val src = SqIt(3)
    val w: Iterator<Shape> = src
    println(src.next())
    println(w.next())
    println(src)
    println(all(w))
    // nullable: null stays null
    val none: Iterator<Shape>? = maybe(0)
    println(none == null)
    println(all(maybe(0)))
    println(all(maybe(2)))
    // a reassigned var, an if branch, a generic function, a list of a type parameter
    var v: Iterator<Shape> = SqIt(1)
    println(sum(v))
    v = SqIt(3)
    println(sum(v))
    // a var whose first value is another class: declared at its Kotlin type, so a later value of another class can be assigned
    var u: Iterator<Shape> = ListIt(listOf<Shape>(Circle(2)))
    println(sum(u))
    u = SqIt(2)
    println(sum(u))
    var same: Iterator<Sq> = SqIt(1)
    same = ListIt(listOf(Sq(9)))
    val read: Iterator<Sq> = same
    println(read.next())
    println(all(pick(true)))
    println(all(pick(false)))
    println(firstOf(SqIt(4)))
    println(all(wrap(listOf(Sq(1), Sq(2)))))
    // Iterator<Int> as Iterator<Any> and as Iterator<Int?>
    val anys: Iterator<Any> = Ints(2)
    while (anys.hasNext()) println(anys.next())
    val boxes: Iterator<Int?> = Ints(2)
    while (boxes.hasNext()) println(boxes.next()?.plus(10))
    // function types: a lambda result, a result, a parameter
    val make: () -> Iterator<Shape> = { SqIt(2) }
    println(sum(make()))
    val f: () -> SqIt = { SqIt(1) }
    val g: () -> Iterator<Shape> = f
    println(all(g()))
    val h: (Iterator<Sq>) -> Int = ::sum
    println(h(SqIt(3)))
    // tuple components
    val p: Pair<Iterator<Shape>, Int> = Pair(SqIt(1), 1)
    println(all(p.first))
    val q: Pair<Iterator<Shape>, Int> = widenPair(Pair(SqIt(2), 2))
    println(all(q.first))
    // a list literal of such classes is built with the target element type
    val ys: List<Iterator<Shape>> = listOf<SqIt>(SqIt(2))
    println(all(ys[0]))
}
