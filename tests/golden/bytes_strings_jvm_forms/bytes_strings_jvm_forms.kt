// GK-009: the JVM forms of the byte conversions (String.toByteArray, kotlin.text.String(bytes), List<Byte>.decodeToString), each one conversion
fun main() {
    val bytes = "héllo".toByteArray()
    println(bytes.size)
    println(String(bytes))
    println(bytes.decodeToString())
    println(bytes.asList().decodeToString())
    println("x".encodeToByteArray().decodeToString() + String("abc".toByteArray()))
    val list: List<Byte> = bytes.asList()
    println(list.decodeToString().length)
}
