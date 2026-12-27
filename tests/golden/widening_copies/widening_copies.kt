// P-766: the copies that the messages about a list, set, tuple or spread of another Go type name (`a List<Set<Sq>> as List<Set<Shape>> (... copy it with `...`)`), as written there
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
class Bag(val xs: List<Sq>) : Iterable<Sq> { override fun iterator(): Iterator<Sq> = xs.iterator() }
class SqIt(var n: Int) : Iterator<Sq> { override fun hasNext() = n > 0; override fun next() = Sq(n--) }

// lists
fun mutableLists(xs: MutableList<MutableList<Int>>): List<List<Int>> = xs.map { it.toList() }
fun mutableListView(xs: MutableList<MutableList<Int>>): Iterable<List<Int>> = xs.map { it.toList() }
fun setsIn(xs: List<Set<Sq>>): List<Set<Shape>> = xs.map<Set<Sq>, Set<Shape>> { it.map<Sq, Shape> { it }.toSet() }
fun listsIn(xs: List<List<Sq>>): List<List<Shape>> = xs.map<List<Sq>, List<Shape>> { it.map<Sq, Shape> { it } }
fun mapsIn(xs: List<Map<String, Int>>): List<Map<String, Int?>> = xs.map<Map<String, Int>, Map<String, Int?>> { it.mapValues<String, Int, Int?> { it.value } }
fun pairsIn(xs: List<Pair<Sq, Int>>): List<Pair<Shape, Int>> = xs.map<Pair<Sq, Int>, Pair<Shape, Int>> { it }
fun pairListsIn(xs: List<Pair<MutableList<Int>, Int>>): List<Pair<List<Int>, Int>> = xs.map<Pair<MutableList<Int>, Int>, Pair<List<Int>, Int>> { Pair(it.first.toList(), it.second) }
fun boxes(xs: MutableList<Int?>): Iterable<Any?> = xs.map<Int?, Any?> { it }
fun maybeBoxes(xs: MutableList<Int?>?): Iterable<Any?>? = xs?.map<Int?, Any?> { it }
fun functions(xs: List<() -> Sq>): List<() -> Shape> = xs.map<() -> Sq, () -> Shape> { it }
fun bags(xs: List<Bag>): List<Iterable<Shape>> = xs.map { val x: Iterable<Shape> = it; x }
fun iterators(xs: List<SqIt>): List<Iterator<Shape>> = xs.map { val x: Iterator<Shape> = it; x }
fun iterables(xs: List<List<Int>>): List<Iterable<Int>> = xs.map { val x: Iterable<Int> = it; x }
fun <T> anys(xs: List<T>): List<Any?> = xs.map<T, Any?> { it }
fun <T : Shape> pairsOfT(xs: List<Pair<T, Int>>): List<Pair<Shape, Int>> = xs.map { val x: Pair<Shape, Int> = it; x }
fun later(f: () -> List<Int?>): () -> List<Any?> = { val xs = f(); xs.map<Int?, Any?> { it } }
fun param(f: (List<Any?>) -> Int): (List<Int?>) -> Int = { xs -> f(xs.map<Int?, Any?> { it }) }

// tuples
fun maps(p: Pair<Map<String, Double>, Int>): Pair<Map<String, Double?>, Int> = Pair(p.first.mapValues<String, Double, Double?> { it.value }, p.second)
fun nested(p: Pair<Pair<Map<String, Sq>, Int>, Int>): Pair<Pair<Map<String, Shape>, Int>, Int> = Pair(Pair(p.first.first.mapValues<String, Sq, Shape> { it.value }, p.first.second), p.second)
fun triple(p: Triple<Int, String, Map<String, Int>>): Triple<Int, String, Map<String, Int?>> = Triple(p.first, p.second, p.third.mapValues<String, Int, Int?> { it.value })
fun sets(p: Pair<Set<Sq>, Int>): Pair<Set<Shape>, Int> = Pair(p.first.map<Sq, Shape> { it }.toSet(), p.second)
fun mutableList(p: Pair<MutableList<Int>, Int>): Pair<List<Int>, Int> = Pair(p.first.toList(), p.second)
fun iterable(p: Pair<List<Int>, Int>): Pair<Iterable<Int>, Int> = Pair<Iterable<Int>, Int>(p.first, p.second)
fun nestedIterable(p: Pair<Pair<List<Int>, Int>, Int>): Pair<Pair<Iterable<Int>, Int>, Int> = Pair(Pair<Iterable<Int>, Int>(p.first.first, p.first.second), p.second)
fun pairIterables(xs: List<Pair<List<Int>, Int>>): List<Pair<Iterable<Int>, Int>> = xs.map<Pair<List<Int>, Int>, Pair<Iterable<Int>, Int>> { Pair<Iterable<Int>, Int>(it.first, it.second) }
fun list(p: Pair<Int, List<Sq>>): Pair<Int, List<Shape>> = Pair(p.first, p.second.map<Sq, Shape> { it })
fun <T, S : T> bounded(p: Pair<List<S>, Int>): Pair<List<T>, Int> = Pair(p.first.map<S, T> { it }, p.second)

// a set as a collection, a spread
fun collection(xs: Set<Int>): Collection<Int> = xs.toList()
fun maybeCollection(xs: Set<Int>?): Collection<Int>? = xs?.toList()
fun shapes(xs: Set<Sq>): Collection<Shape> = xs.toList()
fun count(vararg xs: Iterable<Int>): Int = xs.sumOf { it.sum() }

fun main() {
    val sq = Sq(2)
    println(mutableLists(mutableListOf(mutableListOf(1), mutableListOf(2, 3))))
    println(mutableListView(mutableListOf(mutableListOf(1))).toList())
    println(setsIn(listOf(setOf(sq))).map { s -> s.map { it.area() } })
    println(listsIn(listOf(listOf(sq, Sq(3)))).map { s -> s.map { it.area() } })
    println(mapsIn(listOf(mapOf("a" to 1)))[0]["a"])
    println(pairsIn(listOf(sq to 1))[0].first.area())
    println(pairListsIn(listOf(mutableListOf(1) to 1)))
    println(boxes(mutableListOf(1, null)).toList())
    println(maybeBoxes(null) == null)
    println(functions(listOf({ sq }))[0]().area())
    println(bags(listOf(Bag(listOf(sq)))).map { b -> b.map { it.area() } })
    println(iterators(listOf(SqIt(2))).map { it.next().area() })
    println(iterables(listOf(listOf(1, 2))).map { it.sum() })
    println(anys(listOf("a", null)))
    println(pairsOfT(listOf(sq to 3))[0].first.area())
    println(later { listOf(1, null) }()[0] is Int)
    println(param { it.size }(listOf(1, null)))
    println(maps(mapOf("a" to 1.5) to 1).first["a"])
    println(nested((mapOf("a" to sq) to 1) to 2).first.first["a"]?.area())
    println(triple(Triple(1, "b", mapOf("a" to 1))).third["b"])
    println(sets(setOf(sq) to 1).first.size)
    println(mutableList(mutableListOf(1) to 2))
    println(iterable(listOf(1, 2) to 2).first.sum())
    println(nestedIterable((listOf(1, 2) to 1) to 2).first.first.sum())
    println(pairIterables(listOf(listOf(4, 5) to 1))[0].first.sum())
    println(list(1 to listOf(sq)).second[0].area())
    println(bounded<Any, Int>(listOf(1) to 2))
    println(collection(setOf(1)).size)
    println(maybeCollection(null) == null)
    println(shapes(setOf(sq)).map { it.area() })
    val xs = arrayOf(listOf(1), listOf(2))
    println(count(*xs.map { val x: Iterable<Int> = it; x }.toTypedArray()))
}
