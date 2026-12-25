// P-581: an anonymous object in a default argument that shares a `var` of the default itself is reported at a call that leaves the argument out
interface P<T> { fun next(): T }
fun count(p: P<Int> = run { var n = 0; object : P<Int> { override fun next(): Int { n++; return n } } }): Int = p.next() + p.next()

fun main() {
    println(count())
    println(count(object : P<Int> { override fun next(): Int = 1 }))
}
