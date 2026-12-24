// P-231 (GK-056, GK-057, GK-076, GK-086): String.toLongOrNull, List.subList / takeLast / dropLast, ByteArray + ByteArray / + Byte.

fun index(label: String, i: Int): Int {
    println("index $label")
    return i
}

fun bytes(label: String, vararg b: Byte): ByteArray {
    println("bytes $label")
    return b
}

fun main() {
    // toLongOrNull: Long range, null on bad input and beyond the range, a radix
    println("12".toLongOrNull())
    println("x".toLongOrNull())
    println("9999999999".toLongOrNull())
    println("+7".toLongOrNull())
    println("-9223372036854775808".toLongOrNull())
    println("9223372036854775808".toLongOrNull())
    println("".toLongOrNull())
    println("ff".toLongOrNull(16))
    println("zz".toLongOrNull(10))
    val big = ("9999999999".toLongOrNull() ?: 0L) + 1L
    println(big)
    val parsed: Long? = "41".toLongOrNull()
    if (parsed != null) println(parsed + 1)

    // subList: a view over the same memory for reads, its own memory on append
    val xs = mutableListOf(1, 2, 3, 4, 5)
    val view = xs.subList(1, 3)
    println(view)
    xs[1] = 20
    println(view)
    val grown = view.toMutableList()
    grown.add(99)
    println(grown)
    println(xs)
    val ro = listOf("a", "b", "c", "d")
    println(ro.subList(0, 0))
    println(ro.subList(0, 0).isEmpty())
    println(ro.subList(2, 4))
    println(ro.subList(1, 4).subList(1, 2))
    println(ro.subList(index("from", 1), index("to", 3)))
    try {
        println(ro.subList(2, 9))
    } catch (e: IndexOutOfBoundsException) {
        println("out of bounds")
    }
    // constant bounds that Go would reject at compile time are locals: a run-time failure, as in Kotlin
    try {
        println(ro.subList(3, 1))
    } catch (e: RuntimeException) {
        println("from > to")
    }
    try {
        println(ro.subList(-1, 2))
    } catch (e: IndexOutOfBoundsException) {
        println("negative from")
    }

    // takeLast / dropLast: copies, clamped like take / drop; a negative count throws (golden stdlib_argument_checks)
    val nums = listOf(1, 2, 3, 4)
    println(nums.takeLast(2))
    println(nums.takeLast(0))
    println(nums.takeLast(9))
    println(nums.takeLast(0))
    println(nums.dropLast(1))
    println(nums.dropLast(0))
    println(nums.dropLast(9))
    println(nums.dropLast(0))
    println(emptyList<Int>().takeLast(2))
    println(emptyList<Int>().dropLast(2))
    val tail = xs.takeLast(2).toMutableList()
    tail[0] = 0
    println(xs)
    println(xs.dropLast(3))

    // ByteArray + ByteArray / + Byte: a new array
    val a = byteArrayOf(1, 2)
    val b = byteArrayOf(3)
    val c = a + b
    println(c.contentToString())
    val d = a + ByteArray(0)
    d[0] = 9
    println(a.contentToString())
    println(d.contentToString())
    println((ByteArray(0) + ByteArray(0)).size)
    var acc = ByteArray(0)
    acc += b
    acc += 4.toByte()
    acc = acc + 5
    println(acc.contentToString())
    println((bytes("left", 1) + bytes("right", 2, 3)).contentToString())
}
