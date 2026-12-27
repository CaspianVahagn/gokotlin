// P-712: the class whose equals is true for null is in a file of one selection only; the file that every selection has is one Go file for both
inline fun <T> same(a: T, b: T) = a == b

fun main() {
    val a = make()
    println("${same<Any?>(a, null)} ${listOf<Any?>(a) == listOf<Any?>(null)} ${mapOf<Int, Any?>(1 to a) == mapOf<Int, Any?>(2 to null)}")
}
