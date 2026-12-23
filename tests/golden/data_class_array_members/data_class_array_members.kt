// MQ-001 (P-444): array properties of a data class, as on the JVM: toString and hashCode are of the elements, equals is the identity of the array
data class Publish(val topic: ByteArray, val qos: Int = 0)

data class Arrays(
    val bools: BooleanArray, val chars: CharArray, val shorts: ShortArray, val ints: IntArray,
    val longs: LongArray, val floats: FloatArray, val doubles: DoubleArray, val words: Array<String>,
)

data class Optional(val payload: ByteArray?, val names: Array<String?>?, val nested: Array<List<Int>?>)

data class Box<T>(val items: Array<T>)

fun main() {
    val topic = byteArrayOf(97, 47, 98)
    val p = Publish(topic)
    println(p)
    println(p.hashCode())
    println(p == p.copy())
    println(p == Publish(topic))
    println(p == Publish(byteArrayOf(97, 47, 98)))
    println(p != Publish(byteArrayOf(97, 47, 98)))
    println(p.hashCode() == Publish(byteArrayOf(97, 47, 98)).hashCode())

    val a = Arrays(
        booleanArrayOf(true, false), charArrayOf('a', 'b'), shortArrayOf(1, -2), intArrayOf(3, -4),
        longArrayOf(5L, -6L), floatArrayOf(1.0f, -2.5f), doubleArrayOf(3.0, 0.5), arrayOf("x", "y"),
    )
    println(a)
    // Int is Go's int: a hash that overflows 32 bits on the JVM agrees in its low bits
    println(a.hashCode() and 0xffff)
    println(a == a.copy())
    println(a == a.copy(ints = intArrayOf(3, -4)))

    val none = Optional(null, null, arrayOf(null, listOf(1), emptyList<Int>()))
    println(none)
    println(none.hashCode())
    println(none == none.copy())
    val some = Optional(byteArrayOf(-1), arrayOf("n", null), arrayOf<List<Int>?>())
    println(some)
    println(some.hashCode())
    println(some == none)
    println(none == none.copy(payload = byteArrayOf()))

    println(Box(arrayOf(1, 2)))
    println(Box(arrayOf(1, 2)).hashCode())
    val set = setOf(p, p.copy(), Publish(byteArrayOf(97, 47, 98)))
    println(set.size)
}
