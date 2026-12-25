// P-487: overrides of a `T?` in a library package and in the program that uses it (also compiled against the header of the library).
package lib

interface Source<T> { fun next(): T?; fun put(x: T?): String = "d$x"; val last: T? get() = null }
interface IntSource : Source<Int> { override fun next(): Int? = 40 }
open class Counter(var n: Int?) : Source<Int> { override fun next(): Int? { n = n?.minus(1); return n }; override fun put(x: Int?): String = "c${x ?: "-"}"; override val last: Int? = n }
class Names(override val last: String?) : Source<String> { override fun next(): String? = last?.uppercase() }
class Holder<A>(val a: A) : Source<List<A>> { override fun next(): List<A>? = listOf(a) }
inline fun <T> drain(s: Source<T>, f: (T) -> Unit) { while (true) { val x = s.next() ?: break; f(x) } }
fun sum(s: Source<Int>): Int { var t = 0; for (i in 0 until 3) t += s.next() ?: 0; return t }
