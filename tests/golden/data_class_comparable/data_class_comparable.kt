// P-811: a `Comparable<T>` as the property of a data class or a value class, and `hashCode()`, `equals()` and `toString()` of one. `T` may be named there only, which Go cannot infer.
data class Cmp(val c: Comparable<Int>)
data class CmpN(val c: Comparable<Int>?, val s: Comparable<String>)
data class CmpG<T>(val c: Comparable<T>)
data class CmpGN<T>(val c: Comparable<T>?)
data class CmpS(val c: Comparable<*>)
@JvmInline value class CV(val c: Comparable<Int>)
@JvmInline value class CVN(val c: Comparable<Int>?)
fun forms() {
    println(Cmp(5)); println(Cmp(5) == Cmp(5)); println(Cmp(5) == Cmp(6)); println(Cmp(5).hashCode()); println(Cmp(5).copy(c = 7))
    println(CmpN(null, "a")); println(CmpN(3, "a") == CmpN(3, "a")); println(CmpN(null, "a").hashCode()); println(CmpN(3, "a").hashCode())
    println(CmpG(5)); println(CmpG("x").hashCode()); println(CmpG(5) == CmpG(5))
    println(CmpGN<Int>(null)); println(CmpGN("x").hashCode()); println(CmpGN(5) == CmpGN<Int>(null)); println(CmpGN<Int>(null).hashCode())
    println(CmpS(5)); println(CmpS("a").hashCode())
    println(CV(5)); println(CV(5) == CV(5)); println(CV(5).hashCode()); println(CVN(null)); println(CVN(null).hashCode()); println(CVN(4) == CVN(4))
}

data class Ver(val n: Int) : Comparable<Ver> { override fun compareTo(other: Ver) = n - other.n }
class Big(val n: Int) : Comparable<Big> { override fun compareTo(other: Big) = n - other.n; override fun hashCode() = 7 * n; override fun equals(other: Any?): Boolean { print("eq "); return other is Big && other.n == n }; override fun toString() = "Big$n" }
data class One(val c: Comparable<Big>)
data class Gen<T : Comparable<T>>(val c: T, val d: Comparable<T>)
data class Gen2<T>(val c: Comparable<T>, val l: List<Comparable<T>?>)
data class Many(val name: String, val c: Comparable<Int>, val d: Comparable<String>?) { val twice = c.hashCode() * 2 }
open class Base<T>(val c: Comparable<T>?)
class Impl(c: Comparable<Int>?) : Base<Int>(c) { override fun toString() = "Impl($c ${c.hashCode()} ${c?.hashCode()} ${c?.toString()} ${c?.equals(5)})" }
interface HasC { val c: Comparable<Int> }
data class Ov(override val c: Comparable<Int>) : HasC
data class Var(var c: Comparable<Int>)
fun <T> h(c: Comparable<T>) = c.hashCode()
fun <T> s(c: Comparable<T>) = c.toString()
fun <T> e(c: Comparable<T>, d: Comparable<T>) = c.equals(d)
fun <T> hn(c: Comparable<T>?) = c?.hashCode()
fun uses() {
    val c: Comparable<Int> = 5
    println("1 ${c.hashCode()} ${c.toString()} ${c.equals(5)} ${c.equals(5L)} ${c == c} $c")
    println("2 ${One(Big(3))} ${One(Big(3)).hashCode()} ${One(Big(3)) == One(Big(3))} ${One(Big(3)) == One(Big(4))}")
    println("3 ${Gen(1, 2)} ${Gen("a", "b").hashCode()} ${Gen(Ver(1), Ver(2)) == Gen(Ver(1), Ver(2))} ${Gen(Ver(1), Ver(2)).hashCode()}")
    println("4 ${Gen2(1, listOf(1, null))} ${Gen2("a", listOf("a")) == Gen2("a", listOf("a"))} ${Gen2(1, listOf<Int?>(1, null)).hashCode()}")
    println("5 ${Many("a", 1, "x")} ${Many("a", 1, null).hashCode()} ${Many("a", 1, null) == Many("a", 1, "x")} ${Many("a", 3, null).twice} ${Many("a", 3, null).copy(d = "q")}")
    println("6 ${Impl(5)} ${Impl(null)}")
    println("7 ${Ov(5)} ${Ov(5).hashCode()} ${(Ov(5) as HasC).c.hashCode()}")
    val v = Var(5); v.c = 6; println("8 $v ${v.hashCode()} ${v == Var(6)}")
    println("9 ${h("a")} ${h(1.5)} ${h(true)} ${h('c')} ${h(5L)} ${s(1.0)} ${e(1, 1)} ${e(1, 2)} ${hn<Int>(null)} ${hn(4)} ${h(Ver(3))} ${s(Ver(3))}")
    val (x) = Ov(5); println("10 ${x.hashCode()} ${listOf(Ov(1), Ov(1)).distinct()} ${setOf(One(Big(1))).size}")
    println("11 ${listOf<Comparable<Int>>(1, 2).map { it.hashCode() }} ${listOf<Comparable<Int>?>(1, null).map { it.hashCode() }} ${listOf(Ov(2)) == listOf(Ov(2))}")
    println("14 ${pass(c, listOf(c))} ${h(c)} ${Gen2(c, listOf(c))}")
    val f = c::hashCode; println("12 ${f()} ${(c::toString)()} ${listOf<Comparable<Int>>(1).map(Comparable<Int>::hashCode)}")
    println("13 ${with(c) { hashCode() }} ${c.let { it.toString() + it.hashCode() }} ${Gen2(Big(2000000000), emptyList()).hashCode()}")
}
fun <T> pass(c: Comparable<T>?, l: List<Comparable<T>>) = "$c ${l.size} ${h(l[0])} ${hn(c)}"

fun main() {
    forms()
    uses()
}
