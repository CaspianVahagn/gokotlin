@file:Suppress("NOTHING_TO_INLINE")

// P-337 (MK-27): an inlined call whose body is one expression is that expression: `a && line[1] == '-'.b` stays Go's `&&`, no result temporary in an `if`.

inline val Char.b: Byte get() = code.toByte()

inline fun twice(x: Int): Int = x * 2

// the inlined body has a statement of its own: it keeps its temporary (the `&&` lowers to an `if`)
inline fun logged(x: Int): Int {
    println("logged $x")
    return x
}

var calls = 0
fun next(): Int = ++calls

fun isDash(line: ByteArray): Boolean = line.size > 1 && line[1] == '-'.b

fun dashes(line: ByteArray, a: Boolean): Boolean {
    val x = a && line[1] == '-'.b
    return x
}

fun emDash(line: ByteArray): Int {
    if (line.size > 2 && line[1] == '-'.b && line[2] == '-'.b) return 3
    if (line.size > 1 && (line[1] == '.'.b || line[1] == '<'.b)) return 2
    return 0
}

fun skip(line: ByteArray): Int {
    var i = 0
    while (i < line.size && line[i] == ' '.b) i++
    return i
}

// the receiver of the inline `Map.contains` is the smart cast of a `val`, the same Go map: no copy
class Ids {
    var values: HashMap<String, Boolean>? = null

    fun isNew(key: String): Boolean {
        val vs = values
        return vs == null || key !in vs
    }
}

// the argument is evaluated once, in order, also inside `&&` (a call is no operand an inlined body may repeat)
fun small(n: Int): Boolean = n > 0 && twice(n) < 10 && twice(next()) > 0

fun loggedSmall(n: Int): Boolean = n > 0 && logged(n) < 10

fun main() {
    println(isDash("a-".encodeToByteArray()))
    println(isDash("a".encodeToByteArray()))
    println(dashes("x-".encodeToByteArray(), true))
    println(dashes("x-".encodeToByteArray(), false))
    println(emDash("---".encodeToByteArray()))
    println(emDash("a.".encodeToByteArray()))
    println(emDash("ab".encodeToByteArray()))
    println(skip("   x".encodeToByteArray()))
    val ids = Ids()
    println(ids.isNew("a"))
    ids.values = HashMap<String, Boolean>().also { it["a"] = true }
    println(ids.isNew("a"))
    println(ids.isNew("b"))
    println(small(3))
    println(small(0))
    println(calls)
    println(loggedSmall(4))
    println(loggedSmall(-1))
}
