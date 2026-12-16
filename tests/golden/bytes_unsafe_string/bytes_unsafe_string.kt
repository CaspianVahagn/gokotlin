// P-333 (MK-01): a read-only ByteArray <-> String conversion without a copy (unsafe.String / unsafe.Slice), explicitly named
import go.bytes.equal

fun main() {
    val bytes = "station;12.3".toByteArray()
    val key = bytes.unsafeString(0, 7)
    println(key)
    val m = mapOf("station" to 1)
    println(m[key])
    println(bytes.unsafeString().length)

    // the string shares the array: a later write shows in it (the hazard the name warns of)
    val shared = "abcd".toByteArray()
    val s = shared.unsafeString()
    shared[0] = 90 // 'Z'
    println(s)

    // string -> bytes: read only, the bytes of the string
    val text = "héllo"
    val view = text.unsafeBytes()
    println("${view.size} ${view[0]}")
    println(equal(view, "héllo".toByteArray()))
    println("".unsafeBytes().size)
}
