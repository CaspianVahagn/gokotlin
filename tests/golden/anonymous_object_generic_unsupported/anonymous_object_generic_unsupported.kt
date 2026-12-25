// P-550, P-581: an anonymous object in a default argument that reads a parameter or `this` of the function is reported at a call that leaves the argument out
interface P<T> { fun next(): T }
fun <T> run(x: T, p: P<T> = object : P<T> { override fun next(): T = x }): T = p.next()
class Box(val n: Int) { fun f(p: P<Int> = object : P<Int> { override fun next(): Int = n }): Int = p.next() }

fun main() {
    println(run(3))
    println(Box(2).f())
}
