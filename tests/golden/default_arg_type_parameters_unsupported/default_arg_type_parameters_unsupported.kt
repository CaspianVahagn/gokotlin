// P-551: the type argument that a default needs has to be known at the call
interface P<T> { fun next(): T }
class Z<A>(val xs: List<A>) : P<A> { override fun next(): A = xs.first() }
class Box<T>(val v: T) { fun show(z: P<T> = Z(listOf(v))): String = "${z.next()}" }
fun f(b: Box<*>): String = b.show()

fun main() { println(f(Box(1))) }
