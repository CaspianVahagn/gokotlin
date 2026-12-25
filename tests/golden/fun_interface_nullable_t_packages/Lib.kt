// P-491, P-492: a `fun interface` with a `T?`, a function type and a `vararg` member of a library package, also against its header.
package lib

fun interface Src<T> { fun next(): T? }
fun interface Pred<T> { fun ok(x: T?): Boolean; fun not(x: T?): Boolean = !ok(x) }
fun interface IntSrc : Src<Int>
fun ints(n: Int): Src<Int> { var i = 0; return Src { if (i < n) i++ else null } }
fun first(s: IntSrc): Int? = s.next()
inline fun <T> each(s: Src<T>, f: (T) -> Unit) { while (true) { val x = s.next() ?: break; f(x) } }
class Hooks<T> { var hook: T? = null; fun take(): T? = hook }
interface Var<T> { fun all(vararg xs: Int): T; fun opt(x: T?, vararg xs: String): T? }
open class IntVar : Var<Int> { override fun all(vararg xs: Int): Int = xs.sum(); override fun opt(x: Int?, vararg xs: String): Int? = x?.plus(xs.size) }
