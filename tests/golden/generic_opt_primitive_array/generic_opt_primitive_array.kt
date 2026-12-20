// P-414 (Q589): the nullable result of a generic function whose type argument is a primitive array or `Array<T>` (a Go slice, which has nil)
// is read like a List argument (the value), not through a pointer.

@Suppress("UNCHECKED_CAST")
fun <T> uncheckedOrNull(a: Any?): T? = a as? T

fun <T> orElse(v: T?, d: T): T = v ?: d

fun main() {
    val b: Any? = byteArrayOf(1, 2, 3)
    println(uncheckedOrNull<ByteArray>(b)?.size)
    val n: Any? = null
    println(uncheckedOrNull<IntArray>(n)?.size)
    val ints = uncheckedOrNull<IntArray>(intArrayOf(4, 5))
    if (ints != null) println(ints.sum())
    val bytes: ByteArray? = uncheckedOrNull<ByteArray>(b)
    println(bytes?.joinToString())
    println(uncheckedOrNull<Array<String>>(arrayOf("x", "y"))?.joinToString("+"))
    println(uncheckedOrNull<List<Int>>(listOf(7, 8))?.size)
    // a `ByteArray?` into a `T?` parameter, null and not
    val none: ByteArray? = null
    println(orElse(none, byteArrayOf(9)).size)
    println(orElse(bytes, byteArrayOf(9)).size)
}
