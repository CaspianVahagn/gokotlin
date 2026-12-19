// P-393 (Q940): a constant of a Kotlin type that Go does not default to (`3L`, `2.5f`, `3u`, a `Short`, a `Byte`, `-3L`) written into an `Any` element of
// a mutable collection keeps its Kotlin type there (`m["a"] = 3L` is `m["a"] = int64(3)`), so `is Long` / `is Float` answer as in Kotlin. Int, Double,
// String, Char and Boolean constants are Go's defaults and stay as they are.
fun kinds(v: Any?): String = when (v) {
    null -> "null"
    is Int -> "Int"
    is Long -> "Long"
    is Float -> "Float"
    is Double -> "Double"
    is UInt -> "UInt"
    is ULong -> "ULong"
    is Short -> "Short"
    is Byte -> "Byte"
    is Char -> "Char"
    is String -> "String"
    is Boolean -> "Boolean"
    else -> "other"
}

class Holder<T>(val items: MutableList<T>) {
    fun put(v: T) {
        items.add(v)
    }
}

const val BIG = 5L

fun maps(): String {
    val m = mutableMapOf<String, Any>()
    m["l"] = 3L
    m["f"] = 2.5f
    m["u"] = 3u
    m["s"] = 3.toShort()
    m["b"] = 3.toByte()
    m["n"] = -3L
    m["i"] = 3
    m["d"] = 2.5
    m["c"] = 'c'
    m["t"] = "t"
    m["z"] = true
    m.put("pl", 4L)
    m.put("pf", 1.5f)
    m.put("pi", 4)
    m.getOrPut("gl") { 6L }
    val r = StringBuilder()
    for (k in listOf("l", "f", "u", "s", "b", "n", "i", "d", "c", "t", "z", "pl", "pf", "pi", "gl")) r.append("$k=${kinds(m[k])} ")
    return "${m["l"] is Long} ${m["l"] is Int} ${m["f"] is Float} ${m["u"] is UInt} | $r"
}

fun nullableMaps(): String {
    val m = HashMap<String, Any?>()
    m["l"] = 3L
    m["f"] = 2.5f
    m["x"] = null
    m.put("u", 7u)
    return "${kinds(m["l"])} ${kinds(m["f"])} ${kinds(m["x"])} ${kinds(m["u"])}"
}

fun lists(): String {
    val ys = mutableListOf<Any>()
    ys.add(2.5f)
    ys.add(3L)
    ys += 4L
    ys += 1.5f
    ys.add(3u)
    ys.add(0, -1L)
    ys.add(1)
    ys.add(2.0)
    ys.add('c')
    ys.add("s")
    ys.add(false)
    ys.addAll(listOf(8L, 9))
    ys[1] = 6L
    val zs = ArrayList<Any?>()
    zs.add(5L)
    zs.add(null)
    zs += 2.5f
    return "${ys[0] is Long} ${ys[1] is Float} | ${ys.joinToString(" ") { kinds(it) }} | ${zs.joinToString(" ") { kinds(it) }}"
}

fun arrays(): String {
    val a = arrayOfNulls<Any>(4)
    a[0] = 3L
    a[1] = 2.5f
    a[2] = 3
    val b = Array<Any>(2) { 0 }
    b[0] = 9L
    b[1] = 3u
    return "${a.joinToString(" ") { kinds(it) }} | ${b.joinToString(" ") { kinds(it) }}"
}

fun generics(): String {
    val h = Holder<Any>(mutableListOf())
    h.put(3L)
    h.put(2.5f)
    val xs = mutableListOf<Any>()
    xs.add(BIG)
    // a typed value is already typed and stays as it is
    val l: Long = 8L
    xs.add(l)
    xs.add(l + 1)
    return "${h.items.joinToString(" ") { kinds(it) }} | ${xs.joinToString(" ") { kinds(it) }}"
}

// a constant given to a Go function of the template (`slices.Insert`, `rt.GetOrDefault`) is `any(int64(3))`: Go infers no `any` from an `int64` (P-394: `rt.ListContains` takes an `any`)
fun packageCalls(): String {
    val ys = mutableListOf<Any>(3L, 2.5f, 3)
    ys.add(1, 7L)
    val m = mutableMapOf<String, Any>("a" to 1)
    val d = m.getOrDefault("b", 9L)
    val ps = listOf<Any>(1) + 3L
    return "${kinds(ys[1])} ${3L in ys} ${ys.contains(2.5f)} ${ys.indexOf(3)} ${ys.indexOf(3L)} ${ys.contains(4L)} ${kinds(d)} ${ps.joinToString(" ") { kinds(it) }}"
}

// `Number` and `Comparable<*>` elements are Go `any`s too
fun numbers(): String {
    val ns = mutableListOf<Number>()
    ns.add(3L)
    ns.add(2.5f)
    ns.add(3)
    val cs = mutableMapOf<String, Comparable<*>>()
    cs["l"] = 3L
    cs["s"] = "s"
    return "${ns.joinToString(" ") { kinds(it) }} | ${kinds(cs["l"])} ${kinds(cs["s"])}"
}

fun main() {
    println(maps())
    println(nullableMaps())
    println(lists())
    println(arrays())
    println(generics())
    println(packageCalls())
    println(numbers())
}
