// P-07: unsigned values in a data class, `when`, nullable and `Any`, string conversion, mixed widths, compound assignment.
data class Pixel(val r: UByte, val g: UByte, var alpha: UInt = 255u)

fun kind(x: UInt): String = when (x) {
    0u -> "zero"
    1u, 2u -> "small"
    else -> "other"
}

fun nullable(x: UInt?): String = if (x == null) "none" else "some $x"

fun main() {
    println(kind(0u))
    println(kind(2u))
    println(kind(9u))
    println(nullable(null))
    println(nullable(4u))
    val p = Pixel(10u, 20u)
    println(p)
    println(p.hashCode())
    println(p == Pixel(10u, 20u))
    val any: Any = 5u
    println(any)
    println(any is UInt)
    println(5u.toString())
    println(5uL.toString() + "x")
    val u: UByte = 3u
    val l = 4uL
    println(u + l)
    println(u.compareTo(2u.toUByte()))
    println(1.toUInt() + 2u)
    println("${5u}")
    println(UInt.MAX_VALUE + 1u)
    println(ULong.MAX_VALUE + 1uL)
    println(0xFFFFFFFFu)
    println(4294967295u)
    var x = 5u
    x -= 1u
    x *= 3u
    println(x)
    println(maxOf(3u, 9u))
    val arr = arrayOf(3u, 1u)
    println(arr.size)
    println(x.toULong() + l)
    println(x.toLong() + 1L)
    for (i in 0uL until 3uL) print(i)
    println()
}
