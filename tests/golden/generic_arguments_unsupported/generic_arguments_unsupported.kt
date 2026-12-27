// P-766: the messages about a type argument that a generic declaration cannot take: Kotlin's spelling, the names of the program, a way out (golden generic_arguments_way_out)
data class Point(val x: Int, val y: Int)
class Tag(val name: String) { override fun equals(other: Any?): Boolean = other is Tag; override fun hashCode(): Int = 1 }
interface Named { fun name(): String }
class Box<T>(val m: Map<String, T?>)
class Sh<T>(val t: T) { val b = Box(mapOf("a" to t)) }
class Fn<T>(val f: (T?) -> Int)
fun <K, T> index(xs: List<T>, key: (T) -> K): Map<K, T> { val m = mutableMapOf<K, T>(); for (x in xs) m[key(x)] = x; return m }
fun <T> count(xs: List<T>): Int = xs.toSet().size
val <T> List<T>.kinds: Int get() = toSet().size
val <T> List<T>.gaps: List<T?> get() = this + null
fun <T : Named?> nameOf(t: T): String = t?.name() ?: "none"
fun <U : Named> optName(u: U?): String = nameOf(u)
fun <T> opt(f: () -> T?): Int { val xs = listOf(f()); return xs.size }
open class Base<T> { private val seen = mutableSetOf<T>() }
class Sub : Base<Point>()
fun main() {
    val ps = listOf(Point(1, 2))
    println(index(ps) { it }.size); println(index(ps) { it.x to it.y }.size); println(index(ps) { listOf(it) }); println(index(ps) { Tag("a") }); println(index(ps) { 1.5 })
    println(count(listOf(1, null))); println(count(listOf(Point(1, 2), null))); println(ps.kinds); println(listOf(1).gaps)
    println(Box(mapOf("a" to 1))); println(Sh(1)); println(Fn<Int> { 1 }); println(opt { println("a") })
}
