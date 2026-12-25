// P-510: `A?` in the supertypes of a library's class: the program needs a nullable type argument, also when it is compiled against the header.
package lib

interface P<T> { fun next(): T; fun opt(): T? = null }
interface Mid<M> : P<M?>
class Z<A>(val xs: List<A>) : P<A?> { override fun next(): A? = xs.firstOrNull() }
open class Base<A>(val a: A) : Mid<A> { override fun next(): A? = a }
class By<A>(xs: List<A>) : P<A?> by Z(xs)
fun <A> made(xs: List<A>): P<A?> = Z(xs)
class Latest<A>(xs: List<A>) { private val z = Z(xs); private val all: List<A?> = xs + null; fun last(): A? = z.next(); fun end(): A? = all.last() }
fun <A> described(x: A): String { val l: List<A?> = listOf(x, null); return "${l[0]} ${l[1]}" }
