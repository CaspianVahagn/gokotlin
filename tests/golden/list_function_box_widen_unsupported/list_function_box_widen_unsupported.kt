interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }

// a list inside a function type is copied by `rt.WidenList`, a type assertion per element: a box would stay a box in the `any` (`[0] is Int` false),
// a tuple, a function, a list or a map of another Go type would panic, so each is a diagnostic as for a single list value (P-194, Q543);
// `{ f().map<Int?, Any?> { it } }` builds the list of the target type
fun lists(f: () -> List<Int?>): () -> List<Any?> = f
fun listParam(f: (List<Any?>) -> Int): (List<Int?>) -> Int = f
fun listOfTuples(f: () -> List<Pair<Sq, Int>>): () -> List<Pair<Shape, Int>> = f
fun listOfFunctions(f: () -> List<() -> Sq>): () -> List<() -> Shape> = f
fun mapResult(f: () -> Map<String, Double>): () -> Map<String, Double?> = f
fun listOfLists(xs: List<List<Sq>>): List<List<Shape>> = xs
fun listOfMaps(xs: List<Map<String, Int>>): List<Map<String, Int?>> = xs

fun main() {
    println(lists { listOf(1, null) }()[0] is Int)
}
