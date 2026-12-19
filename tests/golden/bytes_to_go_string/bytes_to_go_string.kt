// P-421: `toGoString()` is Go's `string(b)`: the bytes as they are, malformed UTF-8 kept; `decodeToString()` replaces it by U+FFFD (P-403).
fun main() {
    val bad = byteArrayOf(0xE3.toByte(), 0x81.toByte(), 0x41)
    val raw = bad.toGoString()
    println(raw.toByteArray().size) // 3 bytes, the input's
    println(raw.toByteArray().contentEquals(bad))
    println(bad.decodeToString() == "\uFFFDA")
    println(bad.decodeToString().toByteArray().size) // U+FFFD is 3 bytes, A is 1

    val b = byteArrayOf(66, -1, -1, 67, -61, -87)
    println(b.toGoString(1, 4).toByteArray().contentEquals(byteArrayOf(-1, -1, 67)))
    println(b.toGoString(3).toByteArray().contentEquals(byteArrayOf(67, -61, -87)))
    println(b.toGoString(3) == "C\u00e9")
    println(b.toGoString(4) == "\u00e9")

    val ok = "h\u00e9llo \u20ac".toByteArray()
    println(ok.toGoString() == ok.decodeToString())
    println(ok.toGoString(0, 3))

    ok.toGoString() // a discarded value: no conversion is left
    println("done")
}
