data class D(val s: Short?, val b: Byte?)

var n = 0
fun next(): Short? { n++; println("next $n"); return n.toShort() }
fun nextB(): Byte { n++; println("nextB $n"); return n.toByte() }

fun main() {
    val x: Short? = 1
    val y: Short? = null
    val w: Short = 1
    val z: Byte? = 2
    val v: Byte = 2
    println(x == y)
    println(x != y)
    println(x == w)
    println(w != x)
    println(y == w)
    println(z == v)
    println(v == z)
    println(next() == next())
    println(nextB() != z)
    println(z == nextB())
    println(x == 1.toShort())
    println(x == null)
    when (x) { w -> println("w"); else -> println("else") }
    when (z) { 2.toByte() -> println("two"); null -> println("null"); else -> println("else") }
    when (w) { x -> println("x"); else -> println("else") }
    println(D(1, null) == D(1, null))
    println(D(1, 2) == D(1, null))
    println(x in listOf<Short?>(1, null))
    println(y in listOf<Short?>(1, null))
    println(z in listOf<Byte?>(1, 2))
    println(x!! < 2)
    println(x < w)
    val a: Any = w
    println(x == a)
    println(a == x)
    println(a == z)
}
