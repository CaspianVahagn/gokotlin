// P-572: the last entry of a key wins in a map literal, also a constant key after a variable one
const val ONE = 1
const val A = "a"
val TOP = 1
var counter = 1

enum class Color { RED, GREEN }
@JvmInline
value class Id(val v: Int)
data class P(val x: Int, val y: String)
interface Shape
class Sq(val a: Int) : Shape

val atTop = mapOf(counter to "variable", 1 to "constant")

fun <T> log(x: T): T { println("log $x"); return x }

fun main() {
    val k = "a".length
    val s = "a".repeat(1)
    println(mapOf(k to "x", 1 to "y")[1])
    println(mapOf(1 to "x", k to "y")[1])
    println(mapOf(s to 1, "a" to 2)["a"])
    println(atTop[1])
    println(mapOf(k to "x", ONE to "y", TOP to "z", 2 to "two")[1])
    println(mapOf(s + "b" to "x", A + "b" to "y")["ab"])
    println(mapOf(s[0] to "x", 'a' to "y")['a'])
    println(mapOf((k == 1) to "x", true to "y")[true])
    println(mapOf(k.toLong() to "x", 1L to "y")[1L])
    println(mapOf(k.toByte() to "x", 1.toByte() to "y")[1.toByte()])
    println(mapOf(k.toUInt() to "x", 1u to "y")[1u])
    val c = if (k == 1) Color.RED else Color.GREEN
    println(mapOf(c to "x", Color.RED to "y")[Color.RED])
    println(mapOf(k - 1 to "x", Color.RED.ordinal to "y")[0])
    println(mapOf(Id(k) to "x", Id(1) to "y")[Id(1)])
    println(mapOf(P(k, s) to "x", P(1, "a") to "y")[P(1, "a")])
    println(mapOf<Int, String?>(k to "x", 1 to null)[1])
    // Go replaces a variable by the constant it holds where it goes into an interface
    val five = 5
    println(mapOf<Int, Any>(k to "x", 1 to five)[1])
    println(mapOf<Int, Shape>(k to Sq(1), 1 to Sq(2)).size)
    println(mutableMapOf(k to "x", 1 to "y"))
    println(mapOf(k to mapOf(k to "a", 1 to "b"), 1 to mapOf(k to "c", 1 to "d"))[1]!![1])

    // computed values are stored in the order of the source: the text stays
    println(mapOf(k to log("p"), 1 to log("q"))[1])
    println(mapOf(k to listOf(1), 1 to listOf(2))[1])
    println(mapOf(k to s, 1 to s + "!")[1])

    // one constant written twice: an earlier value with an effect still runs
    println(mapOf(1 to log("a"), 1 to log("b"), 1 to "c"))
    println(mapOf("a" to 1, s to 2, "a" to 3)["a"])
    println(mapOf(A + "b" to 1, "ab" to 2))
    println(mapOf(true to 1, true to 2))
    println(mapOf(log(1) to log("v1"), 1 to log("v2"), log(1) to "v3", 1 to "v4")[1])

    // neither a set nor constant keys alone depend on the order
    println(setOf(k, 1, ONE).size)
    println(mapOf(1 to "x", 2 to "y").size)
}
