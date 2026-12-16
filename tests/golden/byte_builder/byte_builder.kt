// P-333 (MK-02): ByteBuilder is a growable byte buffer over Go's append
fun main() {
    val b = ByteBuilder(4)
    b.append('a'.code.toByte())
    b.append("bc".toByteArray())
    b.append("xyzdefg".toByteArray(), 3, 6)
    b.append("é!")
    println("${b.length} ${b.bytes().decodeToString()}")

    val view = b.bytes()
    b.clear()
    println(b.length)
    b.append("Q")
    println(view.decodeToString(0, 1))
    println(b.toByteArray().decodeToString())
    b.append("rs")
    println(b.bytes().decodeToString())
    println(ByteBuilder().length)
}
