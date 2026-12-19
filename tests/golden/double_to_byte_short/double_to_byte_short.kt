// P-406 (Q827): Double / Float toByte() and toShort() are toInt() (saturating, NaN is 0) and then the low bits, as `Number.toShort()` already was.
fun main() {
    val nan = 0.0 / 0.0
    println(nan.toShort())
    println(nan.toByte())
    val n: Number = nan
    println(n.toShort())
    println(n.toByte())
    val inf = 1.0 / 0.0
    println(inf.toByte())
    println(inf.toShort())
    val neg = -1e30
    println(neg.toShort())
    println(neg.toByte())
    val d = 300.7
    println(d.toByte())
    println(d.toShort())
    val e = -129.9
    println(e.toByte())
    println(e.toShort())
    val f = 70000.5f
    println(f.toShort())
    println(f.toByte())
    val g = (1.0f / 0.0f)
    println(g.toByte())
    println(g.toShort())
    println((-1.5).toByte())
    println(200.9.toShort())
}
