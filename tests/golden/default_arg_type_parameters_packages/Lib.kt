// P-551: defaults of a library that name its type parameters; the private ones are helpers of the library (P-230)
package lib

interface P<T> { fun next(): T }
class Z<A>(val xs: List<A>) : P<A> { override fun next(): A = xs.first() }
class Y<B>(val xs: List<B>, val z: P<B> = Z(xs)) { fun n(m: P<B> = Z(xs.reversed())): String = "${z.next()} ${m.next()}" }
fun <B> yy(xs: List<B>, z: P<B> = Z(xs)): B = z.next()
private class Hidden<A>(val x: A) : P<A> { override fun next(): A = x }
class Safe<T>(val t: T, val z: P<T> = Hidden(t)) { fun get(p: P<List<T>> = Hidden(listOf(t))): List<T> = p.next() }
fun <T> hidden(t: T, z: P<T> = Hidden(t)): T = z.next()
open class Op<T>(val t: T) { open fun f(z: P<T> = Hidden(t)): String = "op ${z.next()}" }
