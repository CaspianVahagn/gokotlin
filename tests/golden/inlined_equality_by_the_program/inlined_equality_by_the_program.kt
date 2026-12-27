// P-668: `a == b` of an inlined body where a is of a class with an equals of its own and b of another type: the program's equals, as on the JVM (the output is that of Kotlin 2.4.21).
class E(val n: Int) {
    override fun equals(other: Any?): Boolean { println("E($n).equals(${other?.toString() ?: "null"})"); return other is D && other.n == n }
    override fun hashCode() = n
    override fun toString() = "E($n)"
}
class D(val n: Int) { override fun toString() = "D($n)" }
data class P(val n: Int)
data class Q(val n: Int)
open class A { override fun equals(other: Any?): Boolean { println("A.equals"); return true }
    override fun hashCode() = 0 }
class B : A()

inline fun <T> eq(a: T, b: T) = a == b
inline fun <T> ne(a: T, b: T) = a != b
fun make(n: Int): E { println("make E $n"); return E(n) }
fun makeD(n: Int): D { println("make D $n"); return D(n) }
fun maybeE(n: Int): E? = if (n > 0) E(n) else null
fun maybeD(n: Int): D? = if (n > 0) D(n) else null

fun maybeInt(n: Int): Int? = if (n > 0) n else null

fun main() {
    println(eq<Any>(E(1), D(1)))
    println(ne<Any>(E(1), D(2)))
    println(eq<Any>(make(2), makeD(2)))
    println(eq<Any>(E(1), "s"))
    println(eq<Any>(E(1), 1))
    println(eq<Any>(E(1), listOf(1)))
    println(eq<Any>(D(1), E(1)))
    println(eq<Any>(P(1), Q(1)))
    println(eq<Any>(A(), B()))
    println(eq<Any>(B(), A()))
    println(eq<Any>(A(), D(1)))
    println("-- nullable")
    for (n in 0..1) {
        println(eq<Any?>(maybeE(n), D(1)))
        println(eq<Any?>(E(1), maybeD(n)))
        println(eq<Any?>(maybeE(n), maybeD(n)))
        println(ne<Any?>(maybeE(n), maybeD(1 - n)))
        println(eq<Any?>(E(1), maybeInt(n)))
    }
}
