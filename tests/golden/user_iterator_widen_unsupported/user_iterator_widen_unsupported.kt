// P-213: an Iterator whose elements rt.Widen cannot convert, given where an Iterator of a wider element type is expected, is reported: a box into an Any?,
// a tuple, an Iterator of other elements, a type parameter whose bound is nullable; also in a function type, as a tuple component and as list elements.
interface Shape {
    fun area(): Int
}

class Sq(val side: Int) : Shape {
    override fun area(): Int = side * side
}

class MaybeInts : Iterator<Int?> {
    override fun hasNext(): Boolean = false
    override fun next(): Int? = null
}

class PairIt : Iterator<Pair<Sq, Int>> {
    override fun hasNext(): Boolean = false
    override fun next(): Pair<Sq, Int> = Pair(Sq(1), 1)
}

class SqIt : Iterator<Sq> {
    override fun hasNext(): Boolean = false
    override fun next(): Sq = Sq(1)
}

class Nested : Iterator<Iterator<Sq>> {
    override fun hasNext(): Boolean = false
    override fun next(): Iterator<Sq> = SqIt()
}

fun anys(it: Iterator<Any?>): Int = if (it.hasNext()) 1 else 0

fun pairs(it: Iterator<Pair<Shape, Int>>): Int = if (it.hasNext()) 1 else 0

fun nestedIts(it: Iterator<Iterator<Shape>>): Int = if (it.hasNext()) 1 else 0

fun <T> anyOf(it: Iterator<T>): Iterator<Any?> = it

fun main() {
    println(anys(MaybeInts()))
    println(pairs(PairIt()))
    println(nestedIts(Nested()))
    val boxes: Iterator<Int?> = MaybeInts()
    println(anys(boxes))
    val make: () -> Iterator<Any?> = { MaybeInts() }
    println(anys(make()))
    val p: Pair<Iterator<Any?>, Int> = Pair(MaybeInts(), 1)
    println(p.second)
    val sqs = listOf(SqIt())
    val xs: List<Iterator<Shape>> = sqs
    println(xs.size)
    println(anys(anyOf(SqIt())))
}
