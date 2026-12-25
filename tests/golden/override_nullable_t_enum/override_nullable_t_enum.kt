// P-487: overrides of a `T?` in enum entries, an enum class, a sealed class, a data object, an exception.
interface Source<T> { fun next(): T?; fun put(x: T?): String = "d$x" }
enum class E : Source<Int> { A { override fun next(): Int? = 1 }, B { override fun next(): Int? = null; override fun put(x: Int?): String = "b${x ?: "-"}" }; }
enum class F(val n: Int?) : Source<Int> { P(1), Q(null); override fun next(): Int? = n; override fun put(x: Int?): String = "$x$n" }
sealed class Node : Source<String> { abstract override fun next(): String? }
class Leaf(val s: String?) : Node() { override fun next(): String? = s }
data object End : Node() { override fun next(): String? = null; override fun put(x: String?): String = x ?: "end" }
class MyEx(val code: Int?) : Exception("my"), Source<Int> { override fun next(): Int? = code }
fun main() {
    for (e in E.entries) println("${e.next()} ${e.put(3)} ${e.put(null)}"); println(E.A.next()?.plus(1)); val s: Source<Int> = E.B; println(s.next()); println(s.put(2))
    println(F.P.next()); println(F.Q.put(4)); val f: Source<Int> = F.P; println(f.next()); println(f.put(null))
    for (n in listOf(Leaf("x"), Leaf(null), End)) { println(n.next()); println(n.put("y")); println(n.put(null)); println("${when (n) { is Leaf -> n.next()?.length; End -> n.next() }}") }
    try { throw MyEx(4) } catch (e: MyEx) { println(e.next()); println(e.put(1)) }
}
