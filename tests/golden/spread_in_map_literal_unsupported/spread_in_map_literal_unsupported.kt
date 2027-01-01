// P-871: the pairs of the array and the other entry of the literal have two Go types; the way out is in the message
fun main() {
    val ps = arrayOf("a" to 1)
    println(mapOf<String, Any>("z" to "q", *ps).size)
    val m = mutableMapOf<String, Any?>("z" to null, *ps)
    println(m.size)
}
