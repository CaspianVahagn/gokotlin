// P-462: a reference to a generic function is instantiated where Go does not infer its type arguments; the output is JVM Kotlin's.
class Bx<T>(val f: (T) -> T, val o: ((T) -> T)?)
data class Two(val a: Int)
fun <T> id(t: T): T = t
fun <T> pair(a: T, b: T): List<T> = listOf(a, b)
fun <A, B> snd(a: A, b: B): B = b
fun <T> mk(): T? = null
fun <T> g(t: T): T = t
fun <T> ap(f: (T) -> T, t: T): T = f(t)
fun <T> ap1(f: (T) -> T): (T) -> T = f
fun <T, R> mp(xs: List<T>, f: (T) -> R): List<R> = xs.map(f)
fun plain(f: (Int) -> Int) = f(4)
fun ret(): (Int) -> Int = ::id
fun retc(b: Boolean): (String) -> String = if (b) ::id else ::g
fun va(vararg fs: (Int) -> Int) = fs.sumOf { it(1) }
fun <T> tva(vararg fs: T) = fs.size
val top: (Int) -> Int = ::id
var topv: ((Int) -> Int)? = ::id
fun nul(f: ((Int) -> Int)?) = f == null
fun dflt(f: (Int) -> Int = ::id) = f(9)
class M { fun <T> me(t: T): T = t; var p: (Int) -> Int = ::id }
fun main() {
    val r: (Int) -> Int = ::id
    println(r(3))
    val f = g<(Int) -> Int>(::id)
    println(f(4))
    println(ap(::id, 5))
    println(ap<String>(::id, "s"))
    println(ap1<Int>(::id)(6))
    println(mp(listOf(1, 2), ::id))
    println(listOf(1, 2).map(::id))
    println(listOf("a").map<String, Any?>(::id))
    println(plain(::id))
    println(ret()(1))
    println(retc(true)("x") + retc(false)("y"))
    println(va(::id, ::g))
    println(tva<(Int) -> Int>(::id, ::g))
    println(top(1))
    println(topv!!(2))
    topv = ::g
    println(topv?.invoke(3))
    topv = null
    println(topv == null)
    println(nul(::id))
    println(dflt())
    var v: (Int) -> Int = ::id
    v = ::g
    println(v(7))
    val m = mapOf<String, (Int) -> Int>("a" to ::id)
    println(m["a"]!!(8))
    val mm = mutableMapOf<String, (Int) -> Int>()
    mm["x"] = ::id
    mm.put("y", ::g)
    println(mm["x"]!!(8) + mm["y"]!!(1))
    val ml = mutableListOf<(Int) -> Int>(::id)
    ml.add(::g)
    ml[0] = ::g
    ml.add(0, ::id)
    println(ml.size)
    println(ml.indexOf(::g))
    println(::id in ml)
    val p: Pair<(Int) -> Int, Int> = Pair(::id, 1)
    println(p.first(2))
    val p2 = Pair<(Int) -> Int, (String) -> String>(::id, ::g)
    println(p2.second("z"))
    val b = Bx<Int>(::id, ::id)
    println(b.f(1) + b.o!!(2))
    val s2: (Int, String) -> String = ::snd
    println(s2(1, "q"))
    val pr: (Int, Int) -> List<Int> = ::pair
    println(pr(1, 2))
    val e = topv ?: ::id
    println(e(5))
    val w: (Int) -> Int = when { r(1) == 1 -> ::id; else -> ::g }
    println(w(11))
    val t: (Int) -> Int = try { ::id } finally { }
    println(t(12))
    val l: () -> (Int) -> Int = { ::id }
    println(l()(13))
    val ar = arrayOf<(Int) -> Int>(::id)
    ar[0] = ::g
    println(ar[0](14))
    val x: ((Int) -> Int)? = ::id
    println(x!!(15))
    println(run<(Int) -> Int> { ::id }(16))
    val mm2 = M()
    println(mm2.p(1))
    mm2.p = ::g
    println(mm2.p(2))
    val tw: (Two) -> Two = ::id
    println(tw(Two(1)))
    val u: (Any?) -> Any? = ::id
    println(u(null))
    val nn: (Int?) -> Int? = ::id
    println(nn(null))
    println(sequenceOf(1, 2).map(::id).toList())
    more(); members()
}
fun <T> ap3(f: (T) -> T, t: T): T = f(t)
fun more() {
    println(ap3(::id, 5L))
    println(ap3<Any?>(::id, 5))
    println(ap3<Long>(::id, 6))
    val o: Any = ::plain
    var a: Any? = null; a = ::ret
    println(a == null)
}
class Box<T>(val t: T) {
    fun get0(): T = t
    fun opt(): T? = null
    fun <R> conv(f: (T) -> R): R = f(t)
    fun self(f: (T) -> T): T = f(t)
    fun mk(): (T) -> T = ::id
}
fun <K, V> kv(k: K, v: V): Map<String, V> = mapOf("$k" to v)
fun isPos(i: Int) = i > 0
fun members() {
    var r: Any? = ap3<Any?>(::id, 5)
    r = "x"
    println(r)
    val b = Box(4)
    println(b.conv(::id))
    println(b.self(::id))
    println(b.mk()(9))
    println(Box("s").mk()("t"))
    val g: () -> Int = b::get0
    println(g())
    val f: (Int, String) -> Map<String, String> = ::kv
    println(f(1, "v"))
    val x: (Box<Int>) -> Int = Box<Int>::get0
    println(x(b))
    for (h in listOf<(Int) -> Int>(::id)) println(h(1))
    println(listOf(2, 3).maxByOrNull(::id))
    println(b.let(::id).t)
    println(5.run(::id))
    println(5.also { id(it) }.takeIf(::isPos))
}
