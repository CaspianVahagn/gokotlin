// P-507: `vararg xs: Int` (an `IntArray`) does not override the `vararg xs: T` of a `Sink<Int>`: the error is at the override also when a call makes the two members ambiguous.
interface Sink<T> { fun put(vararg xs: T): Int }
class I : Sink<Int> { override fun put(vararg xs: Int): Int = xs.size }
fun main() {
    val s: Sink<Int> = I()
    println(s.put(1, 2))
    println(I().put(1, 2, 3))
    println(I().put())
}
