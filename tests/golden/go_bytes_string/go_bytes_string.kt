import go.bytes.*
import go.math.bits.*
import go.strconv.*
import go.unicode.utf8.*

fun main() {
    // a Go []byte is a List<Byte>; a String and its bytes convert with encodeToByteArray / decodeToString
    val data = "héllo".encodeToByteArray()
    println(data.size)
    val upper = toUpper(data.asList())
    println(upper.toByteArray().decodeToString())
    println(contains(data.asList(), "llo".encodeToByteArray().asList()))

    // a struct with a []byte parameter and result, and an int that Go has as another width
    val buf = Buffer()
    buf.write("abc".encodeToByteArray().asList())
    buf.writeByte(100u)
    println(buf.string() + " " + buf.len())
    println(buf.bytes().toByteArray().decodeToString())

    val digits = appendInt("n=".encodeToByteArray().asList(), 255, 16)
    println(digits.toByteArray().decodeToString())
    println(formatUint(255uL, 2))

    // uint32, uint8 and rune
    println(onesCount32(255u))
    println(reverse8(1u))
    println(runeLen('é'))
    val (r, size) = decodeRuneInString("héllo".substring(1))
    println("$r $size")
}
