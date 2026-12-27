// P-737: `is` of a `F?` of a final class is the null test, and `as` / `as?` of an operand of a final class is decided by the types; all output is that of JVM Kotlin
// (but for the value class with several properties, which Kotlin needs a flag for).
interface I { fun hi() = "hi" }
class F(val n: Int) : I
class G
class Box<T>(val v: T)
object Ob
enum class E { A, B }
data class D(val a: Int)
@JvmInline value class L(val s: String)
value class Segment(val start: Int, val stop: Int)
class MyEx(val n: Int) : Exception("my")
class H(var p: F?, val q: StringBuilder?)

var calls = 0
fun mk(x: Boolean): F? { calls++; println("mk"); return if (x) F(1) else null }
fun msb(): StringBuilder { println("msb"); return StringBuilder("m") }
fun seg(p: Boolean): Segment? { println("seg"); return if (p) Segment(1, 2) else null }

fun isF(t: F?) = t is F
fun notF(t: F?) = t !is F
fun isNullableF(t: F?) = t is F?
fun isI(t: F?) = t is I
fun branch(t: F?): String = when (t) { is F -> "F ${t.n}"; null -> "null" }
fun isOb(t: Ob?) = t is Ob
fun isE(t: E?) = t is E
fun aOfD(t: D?) = if (t is D) t.a else -1
fun isL(t: L?) = t is L
fun isEx(t: MyEx?) = t is MyEx
fun appended(t: StringBuilder?) = if (t is StringBuilder) t.append("x").toString() else "null"
fun notRegex(t: Regex?) = t !is Regex
fun isRandom(t: kotlin.random.Random?) = t is kotlin.random.Random
fun sum(x: Segment?) = when (x) { is Segment -> x.start + x.stop; null -> -1 }
fun noSegment(x: Segment?) = x !is Segment
inline fun <reified T> reifiedIs(x: F?) = x is T
inline fun <reified T> reifiedSafe(x: F?) = x as? T
inline fun <reified T> reifiedCast(x: F?) = x as T

fun asAny(t: F?): Any? = t as Any?
fun safeAny(t: F?): Any? = t as? Any
fun asF(t: F?) = t as F
fun asI(t: F?): I = t as I
fun asNullableI(t: F?): I? = t as I?
fun safeI(t: F?): I? = t as? I
fun asG(t: F?) = t as G
fun asNullableG(t: F?) = t as G?
fun safeG(t: F?) = t as? G
fun asAnyOfF(t: F?): Any = t as Any
fun enumAny(t: E?): Any? = t as Any?
fun enumAs(t: E?) = t as E
fun enumSafe(t: E?): E? = t as? E
fun enumSafeI(t: L?): L? = t as? L
fun labelAny(t: L?): Any? = t as Any?
fun dataAny(t: D?): Any? = t as Any?
fun objectAny(t: Ob?): Any? = t as Any?
fun exAny(t: MyEx?): Any? = t as Any?
fun otherBox(x: Box<Any>?) = x as Box<Int>?
fun sameBox(x: Box<Int>?) = x as Box<Int>
fun segmentAs(x: Segment?) = x as Segment

fun t(name: String, f: () -> Unit) {
    try { f() } catch (e: ClassCastException) { println("$name CCE") } catch (e: NullPointerException) { println("$name NPE") }
}

fun tests() {
    println(isF(F(1))); println(isF(null)); println(notF(F(1))); println(notF(null)); println(isNullableF(null))
    println(isI(F(1))); println(isI(null)); println(branch(F(2))); println(branch(null)); println(isOb(Ob)); println(isOb(null)); println(isE(E.B)); println(isE(null))
    println(aOfD(D(5))); println(aOfD(null)); println(isL(L("a"))); println(isL(null)); println(isEx(MyEx(1))); println(isEx(null))
    println(appended(StringBuilder("a"))); println(appended(null)); println(notRegex(Regex("a"))); println(notRegex(null)); println(isRandom(null))
    println(mk(true) is F); println(mk(false) !is F); println(mk(false) is F?)
    val x: F? = mk(true)
    println(x is F)
    println(listOf<F?>(F(1), null).count { it is F })
    println(sum(Segment(3, 4))); println(sum(null)); println(noSegment(null))
    println(seg(false) is Segment)
    val s = seg(true)
    println(s is Segment)
    println(reifiedIs<F>(null)); println(reifiedIs<F?>(null)); println(reifiedIs<I>(F(2))); println(reifiedIs<G?>(null)); println(reifiedIs<G>(F(2)))
    println(reifiedSafe<F>(null)?.n); println(reifiedSafe<I>(F(1))?.hi()); println(reifiedSafe<G>(F(1)))
    t("r1") { println(reifiedCast<F>(F(5)).n) }
    t("r2") { reifiedCast<F>(null); println("passed") }
    t("r3") { println(reifiedCast<G?>(null)) }
    t("r4") { println(reifiedCast<G?>(F(1))) }
    val m = mapOf("a" to F(1))
    println(m["a"] is F); println(m["b"] is F)
    val h = H(null, StringBuilder("sb"))
    println(h.p is F); println(h.q is StringBuilder)
}

fun casts() {
    println(asAny(null) == null); println(asAny(F(1)) != null); println(safeAny(null) == null)
    t("asF") { asF(null); println("passed") }
    println(asF(F(3)).n)
    t("asI") { asI(null); println("passed") }
    println(asNullableI(null) == null); println(safeI(null) == null); println(safeI(F(1))?.hi())
    t("asG") { asG(null); println("passed") }
    t("asG2") { asG(F(1)); println("passed") }
    println(asNullableG(null) == null)
    t("asNullableG") { println(asNullableG(F(1))) }
    println(safeG(null) == null); println(safeG(F(1)) == null)
    t("asAnyOfF") { asAnyOfF(null); println("passed") }
    println(enumAny(null) == null); println(enumAny(E.A))
    t("enumAs") { println(enumAs(E.B)) }
    t("enumNull") { println(enumAs(null)) }
    println(enumSafe(E.B)); println(enumSafe(null)); println(enumSafeI(L("v"))); println(enumSafeI(null))
    println(labelAny(null) == null); println(labelAny(L("q")) == L("q")); println(dataAny(null) == null); println(objectAny(null) == null); println(exAny(null) == null)
    println(otherBox(null) == null)
    t("sameBox") { sameBox(null); println("passed") }
    println(sameBox(Box(3)).v)
    t("segmentAs") { segmentAs(null); println("passed") }
    println(segmentAs(Segment(5, 6)).stop)
}

fun stdlibCasts() {
    val a: Any = StringBuilder("a")
    (a as StringBuilder).append("b")
    println(a as? StringBuilder)
    println(a as? Regex)
    t("a") { a as Regex }
    println(a as StringBuilder)
    val s = StringBuilder("s")
    println(s as StringBuilder); println(s as? StringBuilder); println(s as StringBuilder?)
    println(msb() as? Regex)
    t("msb") { msb() as Regex }
    println(msb() as? StringBuilder)
    val none: StringBuilder? = null
    println(none as? Regex); println(none as? StringBuilder); println(none as Regex?)
    t("none") { none as Regex }
    t("none2") { none as StringBuilder }
}

fun main() {
    tests()
    casts()
    stdlibCasts()
    println(calls)
}
