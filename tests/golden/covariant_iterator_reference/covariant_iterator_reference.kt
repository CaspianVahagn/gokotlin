// P-699: the method value of Go returns the interface, not the iterator class of the reference
class It : Iterator<Int> { var i = 0; override fun next() = i++; override fun hasNext() = i < 2 }
class R : Iterable<Int> { override fun iterator(): It = It() }

fun main() {
    val f = R()::iterator
    println(f().next())
}
