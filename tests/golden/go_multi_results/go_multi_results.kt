import go.bytes.*
import go.math.bits.*

fun main() {
    // P-19 (Q160): several results that each need a conversion (`uint32` is `UInt`, 64 bit in Kotlin) are converted one by one into the Pair
    val (hi, lo) = mul32(3u, 4u)
    println("$hi $lo")
    val big = mul32(4294967295u, 2u)
    println("${big.first} ${big.second}")
    val (sum, carry) = add32(4294967295u, 1u, 0u)
    println("$sum $carry")

    // a `[][]byte` parameter is a list of byte arrays (P-166)
    val parts = listOf(byteArrayOf(97, 98), byteArrayOf(99))
    val joined = join(parts, byteArrayOf(45))
    println(joined.contentToString())
    println(joined.size)
}
