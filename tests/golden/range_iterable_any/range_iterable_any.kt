// P-780, P-862: an inline function that loops over the elements of an `Iterable<Any>` made of a range: they are the integers of the range
fun main() {
    val a: Iterable<Any> = 1..3
    println(a.joinToString())
}
