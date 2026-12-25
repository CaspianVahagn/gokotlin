// P-487: the type arguments of an overridden `T?`: String, numbers, Boolean, Char, enum, value class, classes, interface, collections, arrays, Any, Pair, `Int?`, exception.
interface Source<T> { fun next(): T?; fun put(x: T?): String }
enum class Color { RED, GREEN }
@JvmInline value class Id(val raw: String) { fun len() = raw.length }
class Dog(val n: String) { override fun toString() = "Dog($n)" }
data class P(val a: Int, val b: String)
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area() = s * s }
class SS(val v: String?) : Source<String> { override fun next(): String? = v; override fun put(x: String?): String = if (x == null) "null!" else x + x.length }
class SD(val v: Double?) : Source<Double> { override fun next(): Double? = v; override fun put(x: Double?): String = "$x ${x == 1.5} ${x ?: -1.0} ${x == v}" }
class SB(val v: Boolean?) : Source<Boolean> { override fun next(): Boolean? = v; override fun put(x: Boolean?): String = if (x == true) "yes" else "no $x" }
class SL(val v: Long?) : Source<Long> { override fun next(): Long? { val r = v ?: return 5; return r + 1 }; override fun put(x: Long?): String = "${x == 3L} ${x?.plus(1)} $x" }
class SC(val v: Char?) : Source<Char> { override fun next(): Char? = v; override fun put(x: Char?): String = "$x" + (x == 'c') + (x ?: 'z') }
class SF(val v: Float?) : Source<Float> { override fun next(): Float? = v; override fun put(x: Float?): String = "$x" }
class SBy(val v: Byte?) : Source<Byte> { override fun next(): Byte? = v; override fun put(x: Byte?): String = "$x" }
class SE(val v: Color?) : Source<Color> { override fun next(): Color? = v; override fun put(x: Color?): String = when (x) { null -> "none"; Color.RED -> "r"; Color.GREEN -> x.name } }
class SI(val v: Id?) : Source<Id> { override fun next(): Id? = v; override fun put(x: Id?): String = "${x?.len()} $x ${x == v} ${x?.raw}" }
class SDg(val v: Dog?) : Source<Dog> { override fun next(): Dog? = v; override fun put(x: Dog?): String = "${x?.n} $x ${x === v} ${x == null}" }
class SP(val v: P?) : Source<P> { override fun next(): P? = v?.copy(a = 9); override fun put(x: P?): String = "${x == v} $x ${x?.a}" }
class SSh(val v: Sq?) : Source<Shape> { override fun next(): Shape? = v; override fun put(x: Shape?): String = "${x?.area()} ${x is Sq} ${if (x is Sq) x.s else -1}" }
class SLi(val v: List<Int>?) : Source<List<Int>> { override fun next(): List<Int>? = v; override fun put(x: List<Int>?): String = "$x ${x?.size} ${x == null} ${x == v}" }
class SMl(val v: MutableList<Int>?) : Source<MutableList<Int>> { override fun next(): MutableList<Int>? = v; override fun put(x: MutableList<Int>?): String { x?.add(4); return "$x" } }
class SM(val v: Map<String, Int>?) : Source<Map<String, Int>> { override fun next(): Map<String, Int>? = v; override fun put(x: Map<String, Int>?): String = "$x ${x?.get("a")}" }
class SA(val v: IntArray?) : Source<IntArray> { override fun next(): IntArray? = v; override fun put(x: IntArray?): String = "${x?.size} ${x?.sum()}" }
class SAny(val v: Any?) : Source<Any> { override fun next(): Any? = v; override fun put(x: Any?): String = "$x ${x is String}" }
class SPr(val v: Pair<Int, String>?) : Source<Pair<Int, String>> { override fun next(): Pair<Int, String>? = v; override fun put(x: Pair<Int, String>?): String = "$x ${x?.first}" }
class SN(val v: Int?) : Source<Int?> { override fun next(): Int? = v; override fun put(x: Int?): String = "$x ${x ?: 0} ${x == null}" }
class SEx(val v: Exception?) : Source<Exception> { override fun next(): Exception? = v; override fun put(x: Exception?): String = "${x?.message}" }
fun <T> both(s: Source<T>, a: T?, b: T?): String = "${s.next()} | ${s.put(a)}; ${s.put(b)}"
fun main() {
    println(both(SS("a"), "bc", null)); println(SS("a").next()?.length); println(SS(null).next()); println(SS("a").put("z") + SS("a").put(null))
    println(both(SD(1.5), 1.5, null)); println(SD(1.0).next()); println(SD(null).put(null)); println(SD(Double.NaN).put(Double.NaN))
    println(both(SB(true), true, null)); if (SB(true).next() == true) println("true!")
    println(both(SL(4L), 3L, null)); println(SL(null).next()); println(SL(1).put(3)); println(SL(3).next() == 4L)
    println(both(SC('q'), 'c', null)); println(SC('q').next()); println(SC(null).put('c'))
    println(both(SF(1f), 2.5f, null)); println(SF(1f).put(1f)); println(both(SBy(1), 2, null)); println(SBy(3).next())
    println(both(SE(Color.RED), Color.GREEN, null)); println(SE(null).next()); println(SE(Color.RED).next()?.name); println(SE(Color.RED).put(Color.GREEN))
    println(both(SI(Id("ab")), Id("ab"), null)); println(SI(Id("x")).next()?.len()); println(SI(null).put(null)); println(SI(Id("x")).put(Id("x")))
    val dg = Dog("d"); println(both(SDg(dg), dg, null)); println(SDg(null).next()?.n); println(SDg(dg).put(dg)); println(SDg(null).put(null))
    println(both(SP(P(1, "x")), P(1, "x"), null)); println(SP(null).next()); println(SP(P(1, "y")).put(P(1, "y")))
    println(SSh(Sq(3)).next()?.area()); println(SSh(null).next() == null); println(SSh(null).put(null)); println(SSh(null).put(Sq(2)))
    println(both(SLi(listOf(1, 2)), listOf(1, 2), null)); println(SLi(null).next()); println(SLi(listOf()).next()); println(SLi(null).put(null)); println(SLi(listOf()).put(listOf()))
    println(SMl(mutableListOf(1)).put(mutableListOf(3))); println(SMl(null).next()); println(SMl(mutableListOf(1)).next()?.size); println(SMl(null).put(null))
    println(both(SM(mapOf("a" to 1)), mapOf("a" to 2), null)); println(SM(null).next()?.size)
    println(SA(intArrayOf(1, 2)).next()?.sum()); println(SA(null).next() == null); println(SA(null).put(intArrayOf(3))); println(SA(null).put(null))
    println(both(SAny("s"), "t", null)); println(SAny(null).next()); println(SAny(3).put(3))
    println(both(SPr(1 to "a"), 2 to "b", null)); println(SPr(1 to "a").next()?.second); println(SPr(null).next())
    println(both(SN(3), 4, null)); println(SN(null).next()); println(SN(5).next()?.plus(1)); println(SN(5).put(6)); println(SN(5).put(null))
    println(SEx(IllegalStateException("x")).next()?.message); println(SEx(null).next()); println(SEx(null).put(Exception("m")))
}
