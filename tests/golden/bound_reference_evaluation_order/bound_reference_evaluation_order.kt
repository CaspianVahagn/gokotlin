// P-644: the receiver of a bound reference is evaluated where the reference is: before a later operand that jumps, once per reference, also when nobody reads the reference.
value class V(val x: Double, val y: Double) {
    fun norm(): Double = x * x + y * y
    fun show(p: String = "<"): String = p + x
}
var log = ""
fun make(s: String): V { log += s; return V(1.0, 2.0) }
fun two(a: () -> Double, b: Double): Double = a() + b
fun early(n: Int): Double {
    return two(make("a")::norm, if (n > 1) return -1.0 else n.toDouble())
}
fun early2(n: Int): Double {
    val f: () -> Double = if (n > 0) make("b")::x else make("c")::y
    make("d")::norm
    make("e")::x
    return f() + two(make("f")::x, throw IllegalStateException(log))
}
class Lazy2(v: V) {
    val f: () -> String = v::show
    val g by lazy(v::norm)
    var h: () -> Double = v::y
    init { h = make("i")::x }
}
fun defaults(v: V, f: () -> Double = v::x, g: () -> String = v::show) = g() + f()
fun main() {
    println(early(1))
    println(early(2))
    println(log)
    try { early2(1) } catch (e: IllegalStateException) { println(e.message) }
    val l = Lazy2(V(3.0, 4.0))
    println(l.f() + l.g + l.h())
    println(defaults(V(5.0, 6.0)))
    println(when (val f = make("w")::norm) { else -> f() + f() })
    val m = mapOf("a" to make("m")::norm, "b" to make("n")::norm)
    println(m["a"]!!() + m["b"]!!())
    var i = 0
    val fs = mutableListOf<() -> Double>()
    while (i < 3) { fs.add(V(i.toDouble(), 0.0)::x); i++ }
    println(fs.map { it() })
    println(log)
}
