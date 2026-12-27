// P-665: `minBy` / `maxBy` with a Double or Float key on lists, sets, arrays and sequences: one generic function each
class P(val n: String, val d: Double, val f: Float)
fun dl(xs: List<P>): String = xs.minBy { it.d }.n + xs.maxBy { it.d }.n + xs.minByOrNull { it.d }?.n + xs.maxByOrNull { it.d }?.n
fun fl(xs: List<P>): String = xs.minBy { it.f }.n + xs.maxBy { it.f }.n + xs.minByOrNull { it.f }?.n + xs.maxByOrNull { it.f }?.n
fun ds(xs: Set<String>, k: Map<String, Double>): String = xs.minBy { k[it]!! } + xs.maxBy { k[it]!! } + xs.minByOrNull { k[it]!! } + xs.maxByOrNull { k[it]!! }
fun fs(xs: Set<String>, k: Map<String, Float>): String = xs.minBy { k[it]!! } + xs.maxBy { k[it]!! } + xs.minByOrNull { k[it]!! } + xs.maxByOrNull { k[it]!! }
fun da(xs: Array<P>): String = xs.minBy { it.d }.n + xs.maxBy { it.d }.n + xs.minByOrNull { it.d }?.n + xs.maxByOrNull { it.d }?.n
fun fa(xs: Array<P>): String = xs.minBy { it.f }.n + xs.maxBy { it.f }.n + xs.minByOrNull { it.f }?.n + xs.maxByOrNull { it.f }?.n
fun dq(xs: Sequence<P>): String = xs.minBy { it.d }.n + xs.maxBy { it.d }.n + xs.minByOrNull { it.d }?.n + xs.maxByOrNull { it.d }?.n
fun fq(xs: Sequence<P>): String = xs.minBy { it.f }.n + xs.maxBy { it.f }.n + xs.minByOrNull { it.f }?.n + xs.maxByOrNull { it.f }?.n
fun main() {
    val z = 0.0
    val sets = listOf(listOf(1.0, 2.0), listOf(0.0, -0.0), listOf(-0.0, 0.0), listOf(z / z, 1.0), listOf(1.0, z / z, -1.0))
    val nn = listOf(P("a", z / z, 1f), P("b", z / z, 1f)); println("${dl(nn)} ${fl(nn)} ${da(nn.toTypedArray())} ${dq(nn.asSequence())}")
    for (s in sets) {
        val ps = s.mapIndexed { i, d -> P("p$i", d, d.toFloat()) }
        println("${dl(ps)} ${fl(ps)} ${da(ps.toTypedArray())} ${fa(ps.toTypedArray())} ${dq(ps.asSequence())} ${fq(ps.asSequence())}")
        val names = ps.map { it.n }.toSet()
        println("${ds(names, ps.associate { it.n to it.d })} ${fs(names, ps.associate { it.n to it.f })}")
    }
    println("${listOf<P>().minByOrNull { it.d }} ${listOf("bb", "a").minBy { it.length }} ${listOf("bb", "a").maxBy { it }}")
}
