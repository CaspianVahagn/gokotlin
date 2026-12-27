// P-201: a collection whose Go type differs and that has no conversion is a diagnostic, never Go that does not compile or panics: a set of other elements
// (a set is a Go map, not copied implicitly, as a map is not; a set as an Iterable is a view since P-497: golden iterable_set_values), a list of collections of another Go type (an Iterable of other elements is
// the view rt.WidenIterable since P-210: golden stdlib_iterable_widening)
interface Shape {
    fun area(): Int
}

class Sq(val s: Int) : Shape {
    override fun area(): Int = s * s
}

fun sets(f: () -> Set<Sq>): () -> Set<Shape> = f
fun set(s: Set<Sq>): Set<Shape> = s
fun nullableSet(s: Set<Sq>?): Set<Shape>? = s
fun mutableSet(s: MutableSet<Sq>): Set<Shape> = s
fun setParam(f: (Set<Shape>) -> Int): (Set<Sq>) -> Int = f
fun listOfSets(xs: List<Set<Sq>>): List<Set<Shape>> = xs
fun listOfMutableLists(xs: List<MutableList<Int>>): List<List<Int>> = xs
fun listOfSetsResult(f: () -> List<Set<Sq>>): () -> List<Set<Shape>> = f
fun setAsCollection(xs: Set<Int>): Collection<Int> = xs
fun nullableSetAsCollection(xs: Set<Int>?): Collection<Int>? = xs

fun main() {
    println(set(setOf(Sq(1))).size)
    val sqs = setOf(Sq(2))
    val shapes: Set<Shape> = sqs
    println(shapes.size)
}
