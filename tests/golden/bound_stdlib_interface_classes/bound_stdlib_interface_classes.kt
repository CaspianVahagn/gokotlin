// P-720: the constraint follows where a T is handed on: classes, signatures, variables and results of the bound; a declaration that needs nothing stays [T any]
class R : AutoCloseable { override fun close() { println("r") } }
class Box<T : AutoCloseable>(val t: T) { fun end() = t.close() }
class Keep<T : AutoCloseable>(val t: T)
class Outer<T : AutoCloseable>(val b: Box<T>) { fun done() = b.end() }
interface Src<T : AutoCloseable> { val t: T; fun stop() { t.close() } }
class S(override val t: R) : Src<R>
open class Base<T : AutoCloseable>(val t: T) { open fun stop() = t.close() }
class Derived : Base<R>(R())
class Gen<U : AutoCloseable>(u: U) : Base<U>(u)
fun <T : AutoCloseable> make(t: T) = Box(t)
fun <T : AutoCloseable> endOf(b: Box<T>) { b.end() }
fun <T : AutoCloseable> sizeOf(b: List<Box<T>>) = b.size
fun <T : AutoCloseable> keep(t: T) = Keep(t)
fun <T : AutoCloseable> Box<T>.twice() { end(); end() }
fun <T : AutoCloseable> id(t: T) = t
fun <T : AutoCloseable> loc(t: T) { fun inner() { t.close() }
    inner()
    val f = { t.close() }
    f()
}
fun main() {
    Box(R()).end(); Outer(Box(R())).done(); S(R()).stop(); Derived().stop(); Gen(R()).stop(); make(R()).end(); endOf(make(R()))
    println(sizeOf(listOf(Box(R())))); keep(R()).t.close(); Box(R()).twice(); id(R()).close(); loc(R())
    val x: Box<R> = make(R()); x.end()
}
