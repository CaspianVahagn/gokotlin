// P-403 (Q745): malformed UTF-8 becomes U+FFFD as on the JVM, one per maximal malformed subpart (not one per run, not byte for byte).
fun show(s: String): String {
    val parts = mutableListOf<String>()
    for (c in s) {
        parts.add(c.code.toString(16))
    }
    return parts.joinToString(" ")
}

fun main() {
    val s = byteArrayOf(-1, 65).decodeToString()
    println(s.runeCount()) // `length` counts bytes (D7)
    println(s == "\uFFFDA")
    println(show(byteArrayOf(-1, -1).decodeToString()))
    println(show(byteArrayOf(0xE2.toByte(), 0x82.toByte(), 65).decodeToString()))
    println(show(byteArrayOf(65, 0xE2.toByte(), 0x82.toByte()).decodeToString()))
    println(show(byteArrayOf(0xC0.toByte(), 0x80.toByte()).decodeToString()))
    println(show(byteArrayOf(0xED.toByte(), 0xA0.toByte(), 0x80.toByte()).decodeToString()))
    println(show(byteArrayOf(0xC3.toByte(), 0xA9.toByte(), 0xFF.toByte(), 0xC3.toByte()).decodeToString()))
    val b = byteArrayOf(66, -1, -1, 67, -61, -87)
    println(show(b.decodeToString(1, 4)))
    println(show(b.decodeToString(4)))
    println(show(String(b)))
    println(show(listOf<Byte>(-1, 68).decodeToString()))
    println("héllo €".encodeToByteArray().decodeToString())
}
