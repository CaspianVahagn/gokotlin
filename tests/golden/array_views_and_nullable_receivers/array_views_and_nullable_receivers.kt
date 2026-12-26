fun fBoolean(x: BooleanArray?, y: BooleanArray?) {
    println(x.contentEquals(y))
    println(x contentEquals x)
    println(x.contentToString())
    println(x.contentHashCode())
    if (x != null) {
        val it = x.iterator()
        while (it.hasNext()) println(it.next())
        val w = x.withIndex()
        println(w.map { "${it.index}=${it.value}" })
        for ((i, v) in w) println("$i $v")
        println(x.contentEquals(y ?: x))
    }
}
fun fByte(x: ByteArray?, y: ByteArray?) {
    println(x.contentEquals(y))
    println(x contentEquals x)
    println(x.contentToString())
    println(x.contentHashCode())
    if (x != null) {
        val it = x.iterator()
        while (it.hasNext()) println(it.next())
        val w = x.withIndex()
        println(w.map { "${it.index}=${it.value}" })
        for ((i, v) in w) println("$i $v")
        println(x.contentEquals(y ?: x))
    }
}
fun fInt(x: IntArray?, y: IntArray?) {
    println(x.contentEquals(y))
    println(x contentEquals x)
    println(x.contentToString())
    println(x.contentHashCode())
    if (x != null) {
        val it = x.iterator()
        while (it.hasNext()) println(it.next())
        val w = x.withIndex()
        println(w.map { "${it.index}=${it.value}" })
        for ((i, v) in w) println("$i $v")
        println(x.contentEquals(y ?: x))
    }
}
fun fDouble(x: DoubleArray?, y: DoubleArray?) {
    println(x.contentEquals(y))
    println(x contentEquals x)
    println(x.contentToString())
    println(x.contentHashCode())
    if (x != null) {
        val it = x.iterator()
        while (it.hasNext()) println(it.next())
        val w = x.withIndex()
        println(w.map { "${it.index}=${it.value}" })
        for ((i, v) in w) println("$i $v")
        println(x.contentEquals(y ?: x))
    }
}
class C(val n: Int) { override fun equals(other: Any?) = other is C && other.n == n; override fun hashCode() = n }
fun g(x: Array<String>?, y: Array<String>?, z: Array<out Int>?) {
    println(x.isNullOrEmpty())
    println(z.isNullOrEmpty())
    if (!x.isNullOrEmpty()) println(x.size)
    println(x.orEmpty().size)
    println(z.orEmpty().sum())
    for (s in x.orEmpty()) println(s)
    println(x.contentEquals(y))
    println(x.contentDeepEquals(y))
    println(x.contentToString())
    println(x.contentDeepToString())
    println(x.contentHashCode())
    println(x.contentDeepHashCode())
    println(z.contentToString())
}
fun h(a: Array<Array<Int>>, b: Array<C>, ia: Array<IntArray>?) {
    println(a.contentDeepEquals(arrayOf(arrayOf(1), arrayOf(2))))
    println(a.contentDeepToString())
    println(a.contentDeepHashCode())
    println(ia.contentDeepToString())
    println(ia.contentDeepHashCode())
    println(b.contentEquals(arrayOf(C(1))))
    println(b.contentHashCode())
    val it = b.iterator(); println(it.next().n)
    val w = b.withIndex(); b[0] = C(5); println(w.first().value.n)
    val names = arrayOf("a", "b")
    val v = names.withIndex()
    names[0] = "z"
    println(v.toList().map { it.value })
}
// arrays inside are equal by identity for contentEquals and by their elements for contentDeepEquals
fun nested(x: Array<Array<Int>>?, y: Array<Array<Int>>?) {
    println("${x contentEquals y} ${x contentDeepEquals y} ${x.contentDeepToString()} ${x.contentDeepHashCode()}")
}

fun main() {
    fBoolean(booleanArrayOf(true), booleanArrayOf(true)); fBoolean(booleanArrayOf(true), null); fBoolean(null, booleanArrayOf(true)); fBoolean(null, null); fBoolean(BooleanArray(0), null)
    fByte(byteArrayOf(1), byteArrayOf(1)); fByte(byteArrayOf(1), null); fByte(null, byteArrayOf(1)); fByte(null, null); fByte(ByteArray(0), null)
    fInt(intArrayOf(1), intArrayOf(1)); fInt(intArrayOf(1), null); fInt(null, intArrayOf(1)); fInt(null, null); fInt(IntArray(0), null)
    fDouble(doubleArrayOf(1.5), doubleArrayOf(1.5)); fDouble(doubleArrayOf(1.5), null); fDouble(null, doubleArrayOf(1.5)); fDouble(null, null); fDouble(DoubleArray(0), null)
    g(arrayOf("a"), arrayOf("a"), arrayOf(1, 2)); g(null, arrayOf(), null); g(arrayOf(), null, arrayOf()); g(null, null, null)
    h(arrayOf(arrayOf(1), arrayOf(2)), arrayOf(C(1)), arrayOf(intArrayOf(1)))
    val d = arrayOf(arrayOf(1)); nested(d, arrayOf(arrayOf(1))); nested(d, d); nested(null, d); nested(null, null)
    val none: Array<String>? = null; println("${none contentEquals null} ${(null as IntArray?).contentToString()}")
    val some = arrayOf("s"); println("${some.isNullOrEmpty()} ${some.orEmpty().size}")
}
