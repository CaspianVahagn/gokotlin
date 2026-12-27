// P-663: type tests of classes, enums, value classes, collections and exceptions in an inlined body; the order of the effects
inline fun <reified R> isA(x: Any?) = x is R
inline fun <reified R, T> isB(x: T) = x is R
inline fun <T> until(x: T): Int { var n = 0; do { n++ } while (x is Int && n < 3); return n }
inline fun <T> once(x: T): Int { var n = 0; do { n++ } while (x is Int); return n }
inline fun <T> late(f: () -> T): String = if (f() is String) "s" else "o"
open class O(val k: Int) { override fun equals(other: Any?) = other is Int && other == k; override fun hashCode() = k }
class F2(k: Int) : O(k)
@JvmInline value class M(val v: Int)
enum class Co { A, B }
inline fun <T> which(x: T) = when (x) { is M -> "M"; is Co -> "Co ${x.name}"; is F2 -> "F2 ${x.k}"; is O -> "O ${x.k}"; is Map<*, *> -> "Map"; is Set<*> -> "Set"; is Collection<*> -> "Coll"; is Throwable -> "Thr ${x.message}"; is Int -> "Int"; is Pair<*, *> -> "Pair"; else -> "else" }
inline fun <T> eq(a: T, b: T) = a == b
inline fun <T> shadow(x: T): String { val r = "a"; if (x is Int) { val r = "b"; return r + x } else { val r = "c"; println(r) }; return r }
inline fun <T> eff(f: () -> T, g: () -> T): String = if (f() is Int && g() is Int) "both" else if (f() is String || g() is Int) "one" else "none"
var t = ""
fun <T> tr(s: String, x: T): T { t += s; return x }
fun main() {
    println("${until(1)} ${until("a")} ${once("a")}")
    println("${which(M(1))} ${which(Co.B)} ${which(F2(2))} ${which(O(3))} ${which<O>(F2(4))} ${which(mapOf(1 to 2))} ${which(setOf(1))} ${which(listOf(1))} ${which(IllegalStateException("x"))} ${which(5)} ${which(1 to 2)} ${which('c')}")
    println("${which<Any>(M(1))} ${which<Any>(O(3))} ${which<Any?>(null)}")
    println("${shadow(1)} ${shadow("x")}")
    println(eff({ tr("a", 1) }, { tr("b", 2) }) + t); t = ""
    println(eff({ tr("a", 1) }, { tr("b", "x") }) + t); t = ""
    println(eff({ tr("a", "s") }, { tr("b", 2) }) + t); t = ""
    println(eff<Any>({ tr("a", 1.5) }, { tr("b", 2) }) + t)
    lateinit var s: String
    s = "x"
    println(late { s })
    println("${isB<Int, Int>(1)} ${isB<Number, Int>(1)} ${isB<List<Int>, List<Int>>(listOf(1))} ${isA<Int>(1)} ${isA<String>(null)} ${isA<String?>(null)}")
    val x: Any = 3
    println("${if (x is Int) x + 1 else 0} ${eq<Any>(M(1), 1)} ${eq<Any>(Co.A, 1)} ${eq<Any>(1, Co.A)} ${eq<Any>(1, O(1))} ${eq<Any>(Co.A, Co.A)}")
}
