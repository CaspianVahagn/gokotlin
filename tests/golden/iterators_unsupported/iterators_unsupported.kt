class Empty : Iterator<Int> {
    override fun hasNext(): Boolean = false
    override fun next(): Int = 0
}

class Bag : Iterable<Int> {
    override fun iterator(): Iterator<Int> = Empty()
}

fun main() {
    val xs: Iterable<Int> = Bag()
}
