// P-716: with an equals that is not symmetric, the walks of the stdlib ask the operand that Kotlin asks; a walk of numbers or strings stays as it is
open class P
class A : P() { override fun equals(other: Any?) = other is P; override fun hashCode() = 0; override fun toString() = "A" }
class B : P() { override fun equals(other: Any?) = other is B; override fun hashCode() = 0; override fun toString() = "B" }
fun <T> has(xs: Iterable<T>, x: T) = xs.contains(x)
fun <T> shas(xs: Sequence<T>, x: T) = xs.contains(x)
class Box(val xs: List<P>) : Iterable<P> { override fun iterator() = xs.iterator() }
fun main() {
    println(Box(listOf<P>()).count()); println((1..3).asIterable().contains(2)); println(sequenceOf("a", "b").indexOf("b")); println(mapOf(1 to "a").containsValue("a")); println(listOf(1, 2) - 2)
    val bs = listOf<P>(B()); val a: P = A(); val b: P = B()
    println(has(bs, a)); println(has(listOf<P>(A()), b))
    println(sequenceOf<P>(B()).contains(A())); println(sequenceOf<P>(A()).contains(B()))
    println(shas(sequenceOf<P>(B()), a))
    println(Box(bs).contains(a)); println(a in Box(bs))
    println(Box(bs).indexOf(a)); println(Box(bs).lastIndexOf(a))
    println(Box(listOf(a)).indexOf(b)); println(Box(listOf(a)).lastIndexOf(b))
    println(sequenceOf<P>(B()).indexOf(a)); println(sequenceOf<P>(A()).indexOf(b))
    println(sequenceOf<P>(B()).lastIndexOf(a)); println(sequenceOf<P>(A()).lastIndexOf(b))
    val ib: Iterable<P> = bs
    println(ib.contains(a)); println(ib.indexOf(a)); println(ib.lastIndexOf(a))
    println(mapOf(1 to b).containsValue(a)); println(mapOf(1 to a).containsValue(b))
    println(mutableMapOf(1 to b).containsValue(a))
    println(listOf<P>(B()) - a); println(listOf(a) - b)
    println(listOf<P>(B(), A()) - a)
    val c: Collection<P> = bs
    println(c - a); println(c.minus(element = a))
    println(ib - a); println((ib - b).size)
    println(sequenceOf<P>(B()).minus(a).toList()); println(sequenceOf(a).minus(b).toList())
    println(setOf(b) - a); println(setOf(a) - b)
    println(bs.contains(a)); println(bs.indexOf(a)); println(bs.lastIndexOf(a)); println(setOf(b).contains(a))
    println(arrayOf(b).contains(a)); println(arrayOf(b).indexOf(a)); println(arrayOf(b).lastIndexOf(a))
    println(listOf(b) - listOf(a)); println(listOf(b).intersect(listOf(a))); println(listOf(b) - setOf(a))
    println(mutableListOf(b).remove(a)); println(bs.containsAll(listOf(a)))
}
