// P-07: UByte, UShort, UInt and ULong (D3): literals, wrapping arithmetic, unsigned division and comparison, conversions, ranges.
// UInt is 64 bit like Int (D1): its arithmetic wraps at 2^64 and UInt.MAX_VALUE is 2^64 - 1 (docs/dialect.md, Unsigned integers).

fun describe(x: UInt): String = if (x > 100u) "big $x" else "small $x"

fun sumTo(n: UInt): UInt {
    var total = 0u
    for (i in 1u..n) total += i
    return total
}

fun main() {
    // literals and arithmetic
    val a = 7u
    val b = 3u
    println(a + b)
    println(a - b)
    println(a * b)
    println(a / b)
    println(a % b)
    println(a > b)
    println(a <= b)
    println(a.compareTo(b))
    println(b.compareTo(a))
    println(a.compareTo(a))
    println(a == 7u)
    println(0xFFu)
    println("a=$a b=$b")

    // UByte and UShort: arithmetic promotes to UInt, a conversion narrows (and wraps)
    val byte: UByte = 200u
    println(byte)
    println(byte + byte)
    println((byte + byte).toUByte())
    println(byte.toInt())
    println(byte.toByte())
    val bits: UByte = 0xF0u
    println(bits and 0x3Cu)
    println(bits or 0x0Fu)
    println(bits xor 0xFFu)
    println(bits.inv())
    val short: UShort = 65535u
    println(short)
    println(short + 1u)
    println(short.toUByte())

    // ULong: the full 64 bit range, wrap-around, unsigned division, remainder, comparison and shifts
    val big = 1uL shl 63
    println(big)
    println(big / 3uL)
    println(big % 10uL)
    println(big > 1uL)
    println(big.toLong())
    println(big shr 62)
    val max = ULong.MAX_VALUE
    println(max)
    println(max + 1uL)
    println(max / 2uL)
    println(0uL - 1uL == max)
    println(max.toLong())
    println(max.toDouble())
    println(UInt.MAX_VALUE)
    println(UByte.MAX_VALUE)
    println(UShort.MAX_VALUE)
    println(UByte.MIN_VALUE)
    println(ULong.MIN_VALUE)

    // conversions from the signed types and the floating point types
    val minusOne = -1L
    println(minusOne.toULong())
    println(300.toUByte())
    println(300.toUShort())
    println(3000000000L.toUInt())
    println(40000u.toShort())
    println(255u.toByte())
    println(5u.toDouble())
    val fraction = 3.9
    println(fraction.toUInt())
    val negative = -2.5
    println(negative.toUInt())
    println(negative.toULong())
    println(1e30.toULong())
    println(fraction.toULong())

    // functions, templates and collections
    println(describe(5u))
    println(describe(500u))
    println(sumTo(10u))
    val sizes = listOf(3u, 1u, 2u)
    println(sizes)
    println(sizes.sorted())
    val counts = mutableMapOf<UInt, String>()
    counts[1u] = "one"
    counts[2u] = "two"
    println(counts[2u])
    println(counts.size)
    var counter = 250u
    counter++
    counter += 4u
    println(counter)
    println(counter.hashCode())

    // ranges
    for (i in 0u..3u) print("$i ")
    println()
    for (i in 0u until 3u) print("$i ")
    println()
    for (i in 6u downTo 0u step 3) print("$i ")
    println()
    for (i in 2u downTo 0u) print("$i ")
    println()
    for (i in 10u..14u step 2) print("$i ")
    println()
    val n = 5u
    println(3u in 1u..n)
    println(9u in 1u..n)
    println(5u !in 0u until n)
    for (i in 4uL downTo 3uL) print("$i ")
    println()
}
