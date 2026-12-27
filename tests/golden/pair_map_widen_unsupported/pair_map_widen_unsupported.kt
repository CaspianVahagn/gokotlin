interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }

// a tuple component is widened by a type assertion (`rt.WidenPair`): a map, set or list of another Go type does not pass it, so the tuple is a
// diagnostic, not a panic at run time (P-194, Q542), as a single map value is (P-122); `p.first.mapValues { it.value }` builds the map of the target type
fun maps(p: Pair<Map<String, Double>, Int>): Pair<Map<String, Double?>, Int> = p
fun nestedMaps(p: Pair<Pair<Map<String, Sq>, Int>, Int>): Pair<Pair<Map<String, Shape>, Int>, Int> = p
fun tripleMaps(t: Triple<Int, String, Map<String, Int>>): Triple<Int, String, Map<String, Int?>> = t
fun functionOfMap(p: Pair<() -> Map<String, Int>, Int>): Pair<() -> Map<String, Int?>, Int> = p
fun sets(p: Pair<Set<Sq>, Int>): Pair<Set<Shape>, Int> = p
fun mutableList(p: Pair<MutableList<Int>, Int>): Pair<List<Int>, Int> = p
fun iterable(p: Pair<List<Int>, Int>): Pair<Iterable<Int>, Int> = p
fun nestedIterable(p: Pair<Pair<List<Int>, Int>, Int>): Pair<Pair<Iterable<Int>, Int>, Int> = p
fun nullable(p: Pair<List<Int>, Int>?): Pair<Iterable<Int>, Int>? = p
fun inAList(xs: List<Pair<List<Int>, Int>>): List<Pair<Iterable<Int>, Int>> = xs

fun main() {
    println(maps(Pair(mapOf("a" to 1.0), 1)).first.size)
}
