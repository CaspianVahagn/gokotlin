// P-735: the three members of `Any` with the result type Nothing are reported: the JVM does not override Any's member with them
class S {
    override fun hashCode(): Nothing = error("h")
    override fun toString(): Nothing = error("s")
    override fun equals(other: Any?): Nothing = error("e")
}
interface I {
    override fun toString(): Nothing
}
abstract class A {
    abstract override fun hashCode(): Nothing
}
open class B : A() {
    override fun hashCode(): Nothing = error("b")
}
class Inherits : B()
object O {
    override fun toString(): Nothing = error("o")
}
data class D(val x: Int) {
    override fun toString(): Nothing = error("d")
}
class E : Exception() {
    override fun toString(): Nothing = error("x")
}
enum class N { X; override fun toString(): Nothing = error("n") }
class Fine {
    fun equals(other: Fine): Nothing = error("not Any's")
    fun hashCode(seed: Int): Nothing = error("not Any's")
}
fun main() {
    val anon = object {
        override fun hashCode(): Nothing = error("anon")
    }
    class Local {
        override fun equals(other: Any?): Nothing = error("local")
    }
    println(S())
}
