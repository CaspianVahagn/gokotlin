// P-831: an untyped constant that a variable shifts has the type of what is around the shift in Go: it is written as the `Int` that it is in Kotlin where that matters
const val FIVE = 5

fun main() {
    val n = 2
    println((1 shl n).toDouble())
    println((1 shl n) * 1.5)
    println((300 shr n).toByte())
    println((FIVE shr n) / 2.0)
    println(((FIVE shl n) + 1).toFloat())
    println((maxOf(1, 300) shl n).toDouble())
    println((1 shl n) > 3.5)
    println((1 shl n).inv().toUByte())
    println(-1L ushr n)
    println(-5L ushr n)
    val left = -1L shl n
    println(left * 1L)
    // Go's own form is right here
    println((1 shl n).toLong())
    println((1 shl n).toByte())
    println((1 shl n).toUInt())
    println(1 shl n)
}
