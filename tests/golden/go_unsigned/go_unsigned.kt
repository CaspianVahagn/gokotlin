import go.hash.crc32.*
import go.math.bits.*
import go.strconv.*

fun main() {
    // P-07 (Q155): a Go uint32 / uint64 / uint8 is UInt / ULong / UByte, so a value above the signed range keeps its value
    val sum: UInt = checksumIEEE("hello".encodeToByteArray().asList())
    println(sum)
    println(sum > 900000000u)
    println(rotateLeft32(sum, 8))
    println(reverse8(1u))
    println(leadingZeros64(1uL))
    println(len32(255u))

    // several results, each an unsigned 64 bit value
    val (total, carry) = add64(ULong.MAX_VALUE, 2uL, 0uL)
    println("$total $carry")
    val (hi, lo) = mul64(1uL shl 63, 6uL)
    println("$hi $lo")
    println(formatUint(ULong.MAX_VALUE, 16))
    println(parseUint("18446744073709551615", 10, 64))
}
