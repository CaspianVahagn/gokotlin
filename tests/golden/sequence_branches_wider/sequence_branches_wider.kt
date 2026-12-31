// P-862: `if (c) sequenceOf(null) else sequenceOf(1)` and a wider sequence in every place
interface Shape { fun area(): Int }
class Sq(val side: Int) : Shape { override fun area() = side * side; override fun toString() = "Sq($side)" }
class Ci(val r: Int) : Shape { override fun area() = 3 * r; override fun toString() = "Ci($r)" }
class P(val s: Sequence<Any?>, var t: Sequence<Shape?> = sequenceOf(Sq(9)))

fun show(s: Sequence<Any?>?) = println(s?.toList())
fun va(vararg s: Sequence<Any?>) { for (x in s) println(x.toList()) }
fun ifs(n: Int) = if (n > 0) sequenceOf(null) else sequenceOf(1)
fun ifr(n: Int): Sequence<Any?> { return if (n > 0) sequenceOf(1) else sequenceOf("a") }
fun early(n: Int): Sequence<Any> { if (n > 0) return sequenceOf(1); return sequenceOf("e") }
fun <T> id(x: T): T = x
fun <T> pick(n: Int, a: T, b: T): T = if (n > 0) a else b
inline fun <T> pickI(n: Int, a: () -> T, b: () -> T): T = if (n > 0) a() else b()

fun main() {
    val n = "ab".length
    val y = if (n > 0) sequenceOf(null) else sequenceOf(1)
    println(y.toList())
    val y1 = if (n > 5) sequenceOf(null) else sequenceOf(1)
    println(y1.toList())
    println(ifs(0).toList()); println(ifs(1).toList()); println(ifr(0).toList()); println(ifr(1).toList())
    println(early(0).toList()); println(early(1).toList())
    val y2 = if (n > 0) sequenceOf(1, null) else sequenceOf(1)
    println(y2.toList())
    val y3 = if (n > 5) sequenceOf("a") else sequenceOf(1)
    println(y3.toList())
    val ints = sequenceOf(1, 2)
    val nulls: Sequence<Int?> = sequenceOf(null)
    val y4 = if (n > 5) nulls else ints
    println(y4.toList())
    val y5 = when (n) { 1 -> nulls; 2 -> ints; else -> sequenceOf("w") }
    println(y5.toList())
    val y6 = try { ints } catch (e: Exception) { nulls }
    println(y6.toList())
    val y7 = try { if (n > 0) throw Exception("x"); ints } catch (e: Exception) { sequenceOf("c") }
    println(y7.toList())
    val m: Sequence<Int>? = if (n > 5) ints else null
    val y8 = m ?: sequenceOf("elvis")
    println(y8.toList())
    val m2: Sequence<Int>? = if (n > 1) ints else null
    val y9 = m2 ?: nulls
    println(y9.toList())
    val z = if (n > 0) sequenceOf(Sq(1)) else sequenceOf(Ci(1))
    println(z.sumOf { it.area() })
    println((if (n > 0) sequenceOf(Sq(1)) else sequenceOf(null)).toList())
    println((if (n > 5) emptySequence() else sequenceOf(1, null)).toList())
    val e1 = if (n > 5) sequenceOf(1) else emptySequence<Any>()
    println(e1.toList())
    val e2 = if (n > 5) sequenceOf(1) else null
    println(e2?.toList())
    var v: Sequence<Any?> = ints
    println(v.toList())
    v = if (n > 0) ints else nulls
    show(v)
    show(ints); show(nulls); show(m); show(m2)
    show(if (n > 0) ints else nulls)
    va(ints, nulls, sequenceOf("v"))
    val p = P(ints); println(p.s.toList()); p.t = sequenceOf(Ci(2)); println(p.t.toList())
    println(P(nulls, sequenceOf(Sq(3), null)).t.toList())
    val f: (Int) -> Sequence<Any?> = { if (it > 0) ints else nulls }
    println(f(0).toList()); println(f(1).toList())
    val g = { k: Int -> if (k > 0) ints else sequenceOf("g") }
    println(g(0).toList()); println(g(1).toList())
    val l = listOf(ints, nulls, sequenceOf("L"))
    println(l.map { it.toList() })
    val l2: List<Sequence<Any?>> = listOf(ints, nulls)
    println(l2.map { it.toList() })
    val mm = mapOf(1 to ints, 2 to nulls)
    println(mm[1]?.toList()); println(mm[2]?.toList())
    val pr = Pair(ints, nulls); val pw: Pair<Sequence<Any?>, Sequence<Any?>> = pr
    println(pw.first.toList()); println(pw.second.toList())
    println(pick(1, ints, nulls).toList()); println(pick(0, ints, nulls).toList())
    println(pickI(1, { ints }, { nulls }).toList()); println(pickI(0, { ints }, { sequenceOf("i") }).toList())
    val w: Sequence<Any?> = id(ints); println(w.toList())
    val run1 = run { if (n > 0) ints else nulls }
    println(run1.toList())
    val ml = mutableListOf<Sequence<Any?>>(); ml.add(ints); ml += nulls; ml.add(sequenceOf("m"))
    println(ml.map { it.toList() })
    val let1 = n.let { if (it > 7) return@let nulls; ints }
    println(let1.toList())
    val fl = sequenceOf(1, 2).flatMap { if (it > 1) nulls else ints }
    println(fl.toList())
    val fl2 = listOf(1, 2).flatMap { if (it > 1) nulls else ints }
    println(fl2)
    println(sequenceOf(ints, nulls).flatten().toList())
    val s3: Sequence<Sequence<Any?>> = sequenceOf(ints)
    println(s3.flatten().toList())
    println(ints.zip(if (n > 0) nulls else ints).toList())
}
