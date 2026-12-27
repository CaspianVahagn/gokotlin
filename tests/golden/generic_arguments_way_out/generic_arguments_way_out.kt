// P-766: the ways out that the messages about a type argument name (golden generic_arguments_unsupported), each with the result of the JVM
data class Point(val x: Int, val y: Int)
class Tag(val name: String) { override fun equals(other: Any?): Boolean = other is Tag && other.name == name; override fun hashCode(): Int = name.length }
data class Line(val points: List<Point>)
interface Named { fun name(): String }
class Dog : Named { override fun name() = "dog" }
class Z<A>(val xs: List<A>) { val all: List<A?> = xs + null; fun last(): A? = all.lastOrNull() }

fun countPoints(xs: List<Point>): Int = xs.toSet().size
fun <V> byPoint(m: Map<Point, V>): Int = m.size
fun countPairs(xs: List<Pair<Int, String>>): Int = xs.toSet().size
fun countLists(xs: Set<List<Int>>): Int = xs.size
fun countTags(xs: List<Tag>): Int = xs.toSet().size
fun countLines(xs: List<Line>): Int = xs.toSet().size
fun countDoubles(xs: List<Double>): Int = xs.toSet().size
fun uniq(xs: List<Exception>): Set<Exception> = xs.toSet()
fun <T> count(xs: List<T>): Int = xs.toSet().size
fun <T> countIn(xs: List<T>): Int { val seen = mutableListOf<T>(); for (x in xs) if (x !in seen) seen.add(x); return seen.size }
fun <K, T> index(xs: List<T>, key: (T) -> K): Map<K, T> { val m = mutableMapOf<K, T>(); for (x in xs) m[key(x)] = x; return m }
fun <T : Named?> nameOf(t: T): String = t?.name() ?: "none"
fun <U : Named> optName(u: U?): String = if (u != null) nameOf(u) else "null"
fun <T> opt(f: () -> T?): Int { val xs = listOf(f()); return xs.size }

fun main() {
    val ps = listOf(Point(1, 2), Point(1, 2), Point(3, 4))
    println(countPoints(ps)); println(byPoint(mapOf(Point(1, 2) to "a"))); println(countPairs(listOf(1 to "a", 1 to "a")))
    println(countLists(setOf(listOf(1), listOf(1)))); println(countTags(listOf(Tag("a"), Tag("a")))); println(countLines(listOf(Line(ps), Line(ps)))); println(countDoubles(listOf(1.5, 1.5)))
    val e = IllegalStateException("a")
    println(uniq(listOf(e, e)).size)
    println(countIn(ps)); println(countIn(listOf(listOf(1), listOf(1)))); println(countIn(listOf(Tag("a"), Tag("a")))); println(countIn(listOf(1, null, null))); println(countIn(listOf(1 to 2, 1 to 2)))
    println(countIn(listOf(1.5, 1.5))); println(countIn<Exception>(listOf(e, e))); println(countIn(listOf(Line(ps), Line(ps)))); println(countIn(listOf(ps[0], null, ps[1], null)))
    println(count(listOf(1, null, 1).filterNotNull())); println(count(listOf("a", null).filterNotNull()))
    println(index(ps) { it.x }.keys.sorted()); println(index(ps) { "${it.x},${it.y}" }.size)
    println(optName(Dog())); println(optName<Dog>(null))
    println(Z<Int?>(listOf(4)).last()); println(Z(listOf<Int?>(4)).xs); println(Z<String?>(listOf("a")).all)
    println(opt<Boolean?> { println("a"); true })
}
