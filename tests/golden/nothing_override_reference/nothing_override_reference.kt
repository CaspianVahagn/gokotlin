// P-724: the Go method value of such a member has a result, the Kotlin reference has none
class Empty : Iterator<Int> {
    override fun hasNext() = false
    override fun next(): Nothing = throw NoSuchElementException()
}

fun main() {
    val next = Empty()::next
    println(runCatching { next() }.isFailure)
}
