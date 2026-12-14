// P-312: ByteArray.view(from, to) is Go's b[from:to:to] (same memory, no copy), decodeToString(from, to) is string(b[from:to]) (one conversion)
import go.bytes.equal
import go.encoding.binary.uvarint
import go.strconv.appendInt
import go.strings.newReader

var calls = 0

fun next(b: ByteArray): ByteArray {
    calls++
    return b
}

fun main() {
    val buf = "station;12.3\nother;-4.5\n".toByteArray()

    // decodeToString of a range: the map key is read without a copy of the range
    val counts = mutableMapOf<String, Int>()
    counts["station"] = 1
    val semi = 7
    println(counts[buf.decodeToString(0, semi)])
    println(buf.decodeToString(semi + 1, semi + 5))
    println(buf.decodeToString(13).trim())

    // a view shares the memory: a write through it shows in the array, and the other way round
    val v = buf.view(0, 7)
    v[0] = 83 // 'S'
    println(buf.decodeToString(0, 7))
    buf[1] = 84 // 'T'
    println(v.decodeToString())
    println(v.size)

    // Go fills a view in place: read into the rest of a buffer after the bytes it keeps
    val block = ByteArray(10)
    block[0] = 62 // '>'
    val n = newReader("abcdefgh").read(block.view(1))
    println("$n ${block.decodeToString(0, n + 1)}")

    // Go functions take a view: bytes.Equal on a range, a varint at an offset
    println(equal("station".toByteArray(), "the station".toByteArray().view(4, 11)))
    val (word, width) = uvarint(byteArrayOf(0, -84, 2).view(1))
    println("$word $width")

    // the capacity ends at toIndex: a Go append to the view does not write into the array behind it
    val digits = "0123456789".toByteArray()
    val grown = appendInt(digits.view(0, 2), 77L, 10)
    println("${grown.decodeToString()} ${digits.decodeToString()}")

    // the receiver of view(from) is evaluated once
    val tail = next(digits).view(8)
    println("${tail.decodeToString()} $calls")
}
