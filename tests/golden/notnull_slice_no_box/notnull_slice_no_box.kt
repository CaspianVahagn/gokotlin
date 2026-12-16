// P-331 (MK-23): `x!!` of a collection or an array tests the Go slice / map / pointer against nil without converting it to `any` (no allocation).

class Node(val id: Int)

fun total(p: ByteArray?): Int {
    var sum = 0
    for (b in p!!) sum += b
    return sum
}

fun firstOf(xs: List<String>?): String = xs!![0]

fun count(m: Map<String, Int>?, k: String): Int = m!![k] ?: 0

fun has(s: Set<String>?, k: String): Boolean = k in s!!

fun grow(xs: MutableList<Int>?): Int {
    val list = xs!!
    list.add(list.size)
    return list.size
}

fun bytes(x: Any?): ByteArray? = x as? ByteArray

fun main() {
    println(total(byteArrayOf(1, 2, 3)))
    // a ByteArray? that is empty is no null
    println(total(ByteArray(0)))
    println(firstOf(listOf("a", "b")))
    println(count(mapOf("k" to 4), "k"))
    println(has(setOf("x"), "x"))
    println(grow(mutableListOf(7, 8)))
    val ints: IntArray? = intArrayOf(5, 6)
    println(ints!!.size)
    val raw: ByteArray? = bytes("hi".encodeToByteArray())
    val sure = raw as ByteArray
    println(sure.size)
    val n: Node? = Node(3)
    println(n!!.id)
    try {
        total(null)
    } catch (e: NullPointerException) {
        println("npe: ByteArray")
    }
    try {
        firstOf(null)
    } catch (e: NullPointerException) {
        println("npe: List")
    }
    try {
        count(null, "k")
    } catch (e: NullPointerException) {
        println("npe: Map")
    }
    try {
        grow(null)
    } catch (e: NullPointerException) {
        println("npe: MutableList")
    }
    try {
        val none: ByteArray? = bytes(1)
        println((none as ByteArray).size)
    } catch (e: NullPointerException) {
        println("npe: as ByteArray")
    }
}
