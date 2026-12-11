// P-208: where a class of the program that implements Iterable, or a collection of a type parameter, cannot be converted to the expected type: a diagnostic,
// never Go that does not compile (P-209 / P-210: also an interface of the program that extends Iterable and a stdlib Iterable, whose elements rt.Widen cannot convert)
interface Shape {
    fun area(): Int
}

class Sq(val side: Int) : Shape {
    override fun area(): Int = side * side
}

class ListIt<T>(private val items: List<T>) : Iterator<T> {
    private var at = 0
    override fun hasNext(): Boolean = at < items.size
    override fun next(): T = items[at++]
}

class Bag(private val items: List<Sq>) : Iterable<Sq> {
    override fun iterator(): Iterator<Sq> = ListIt(items)
}

class Maybes(private val items: List<Int?>) : Iterable<Int?> {
    override fun iterator(): Iterator<Int?> = ListIt(items)
}

class PairBag(private val items: List<Pair<Sq, Int>>) : Iterable<Pair<Sq, Int>> {
    override fun iterator(): Iterator<Pair<Sq, Int>> = ListIt(items)
}

class BagBag(private val items: List<Bag>) : Iterable<Bag> {
    override fun iterator(): Iterator<Bag> = ListIt(items)
}

interface MaybeInts : Iterable<Int?>

// elements that rt.Widen cannot convert: a box into an Any?, a tuple of other type arguments, an Iterable class as an Iterable of other elements
fun boxes(m: Maybes): Iterable<Any?> = m
fun pairs(p: PairBag): Iterable<Pair<Shape, Int>> = p
fun nested(b: BagBag): Iterable<Iterable<Shape>> = b
fun boxesLater(f: () -> Maybes): () -> Iterable<Any?> = f
// an interface of the program that extends Iterable (P-209) of elements that rt.Widen cannot convert
fun fromMaybeInts(m: MaybeInts): Iterable<Any?> = m
// a stdlib Iterable (P-210) of such elements: boxes, tuples, Iterables of other elements, a type parameter that may be a box
fun iterableBoxes(xs: Iterable<Int?>): Iterable<Any?> = xs
fun iterablePairs(xs: Iterable<Pair<Sq, Int>>): Iterable<Pair<Shape, Int>> = xs
fun iterableNested(xs: Iterable<Iterable<Sq>>): Iterable<Iterable<Shape>> = xs
fun iterableBoxesLater(f: () -> Iterable<Int?>): () -> Iterable<Any?> = f
fun <T> iterableOfNullableT(xs: Iterable<T>): Iterable<Any?> = xs
// a list of such classes as a list of Iterables of other elements (rt.WidenList would panic)
fun bags(xs: List<Bag>): List<Iterable<Shape>> = xs
fun bagsLater(f: () -> List<Bag>): () -> List<Iterable<Shape>> = f
// collections of a type parameter whose Go type differs and that no conversion takes
fun <T> anyList(xs: List<T>): List<Any?> = xs
fun <T> anyListLater(f: () -> List<T>): () -> List<Any?> = f
fun <T : Shape> setOfT(xs: Set<T>): Set<Shape> = xs
fun <T : Shape> mapOfT(m: Map<String, T>): Map<String, Shape> = m
fun <T : Shape> mapOfTLater(f: () -> Map<String, T>): () -> Map<String, Shape> = f
fun <T : Shape> pairListOfT(xs: List<Pair<T, Int>>): List<Pair<Shape, Int>> = xs

fun main() {
    println(boxes(Maybes(listOf(1, null))).iterator().hasNext())
    println(pairs(PairBag(listOf())).iterator().hasNext())
    println(nested(BagBag(listOf())).iterator().hasNext())
    println(boxesLater { Maybes(listOf()) }().iterator().hasNext())
    println(bags(listOf(Bag(listOf()))).size)
    println(bagsLater { listOf() }().size)
    println(anyList(listOf(1)).size)
    println(anyListLater { listOf(1) }().size)
    println(iterableBoxes(listOf(1, null)).iterator().hasNext())
    println(iterablePairs(listOf()).iterator().hasNext())
    println(iterableNested(listOf()).iterator().hasNext())
    println(iterableBoxesLater { listOf() }().iterator().hasNext())
    println(iterableOfNullableT(listOf(1)).iterator().hasNext())
    println(setOfT(setOf(Sq(1))).size)
    println(mapOfT(mapOf("a" to Sq(1))).size)
    println(mapOfTLater { mapOf("a" to Sq(1)) }().size)
    println(pairListOfT(listOf(Sq(1) to 1)).size)
}
