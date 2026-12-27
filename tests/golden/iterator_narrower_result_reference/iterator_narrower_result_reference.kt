// P-722: the method value of Go returns the interface of the Iterable, not the stdlib iterator of the reference
class L : Iterable<Int> { override fun iterator(): ListIterator<Int> = listOf(1).listIterator() }

fun main() {
    val f = L()::iterator
    println(f().hasPrevious())
}
