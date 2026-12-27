// P-780: an inline function that loops over the elements of an `Iterable<Any>` made of a range is reported with a way out
fun main() {
    val a: Iterable<Any> = 1..3
    println(a.joinToString())
}
