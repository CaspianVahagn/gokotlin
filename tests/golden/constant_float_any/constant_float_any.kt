// P-495: a constant `Float` expression is rounded to 32 bits, also where it goes into an `Any` (Go would give an untyped constant its default type, a float64)
// and where two constants are compared (Go compares them exactly).
const val T = 1f / 3
const val N = 16777216f
fun show(x: Any) = println("$x ${x is Float} ${x is Double}")
fun main() {
    main2()
    println(1f / 3)
    println(1f / 3f)
    val x: Any = 1f / 3
    println(x is Float)
    show(1f / 3)
    println(16777216f + 1f + 1f)
    show(16777216f + 1f + 1f)
    println(N + 1f + 1f)
    show(N + 1f)
    show(T)
    println(T * 3)
    println("${1f / 3} ${T}")
    println(listOf(1f / 3, 0.1f + 0.2f))
    val v = mutableListOf<Any>()
    v.add(0.1f * 3)
    println(v)
    show(0.1f + 0.2f)
    show(-(1f / 3))
    show(5f % 3f)
    show((1f/3) * 3)
    show((100.toByte() + 100.toByte()))
    show(100.toShort())
    show((-100).toByte())
    show('a' + 1)
    show(1L shl 40)
    show(3u + 4u)
    show(1.5f + 1)
    show(2f.toDouble())
    show(1f.toInt())
    val s: Short = (30000 + 10000).toShort()
    show(s)
    println(x == 1f/3)
    println(x.equals(1f/3))
}
fun ret(): Any = 1f / 3
fun <T> id(x: T): T = x
fun va(vararg xs: Any) = xs.forEach { show(it) }
class Box(val v: Any)
fun more(c: Boolean, n: Int) {
    val a: Any = if (c) 1f else 2f
    show(a)
    val b: Any = when (n) { 0 -> 1f / 3; 1 -> 2L + 3L; else -> 3u + 4u }
    println("$b ${b is Float} ${b is Long} ${b is UInt} ${b is Int}")
    val d: Any? = if (c) 1f / 3 else null
    println("$d ${d is Float}")
    show(ret())
    show(id(1f / 3))
    val y: Float? = 1f / 3
    println("$y ${y == 1f / 3}")
    va(1f / 3, 1f + 1f)
    println(Box(1f / 3).v is Float)
    println(mapOf("a" to 1f / 3))
    println(1f / 3 to 2f)
    val m = mutableMapOf<String, Any>()
    m["k"] = 1f / 3
    println(m)
    val n2: Number = 1f / 3
    println("$n2 ${n2 is Float}")
    val any: Any = 1f / 3
    println("${any == 1f / 3} ${any as Float} ${any as? Double}")
    val z: Any = 'a' + 1
    println(z is Char)
    val u: Any = 3u + 4u
    println("${u is UInt} ${u is Int} ${u == 7u}")
    val l: Any = (1L shl 40) + 1
    println("${l is Long} ${l == 1099511627777L}")
    var w: Any = 1
    w = 1f / 3
    show(w)
    listOf<Any>(1f / 3).forEach { show(it) }
    println(16777216f + 1f == 16777216f)
    println((16777216f + 1f).toDouble())
    println(0.1f * 3 > 0.3f)
}
fun main2() { more(true, 0); more(false, 1); more(false, 2) }
