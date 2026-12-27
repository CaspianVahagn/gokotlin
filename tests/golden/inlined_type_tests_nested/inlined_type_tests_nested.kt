// P-663: decided type tests in the condition of a caller, in a loop, behind `&&` / `||`, in a reified function; what an operand does still happens
inline fun <T> eq(a: T, b: T) = a == b
inline fun <T> isDouble(a: T): Boolean = a is Double
inline fun <T> isDoubleLong(a: T): Boolean { if (a is Double) return true; return false }
inline fun <reified R> List<Any?>.firstOf(): R? { for (x in this) if (x is R) return x; return null }
inline fun <reified R, T> only(a: T): R? = if (a is R) a else null
inline fun <reified T> isType(x: Any?) = x is T
inline fun <T> show(x: T, f: (T) -> String): String = if (x is Int) "int" else if (x is String) f(x) else f(x) + "!"
inline fun <T> nested(x: T) = if (isDouble(x)) "d" else if (eq<Any?>(x, 1)) "one" else "n"
inline fun <T> loop(x: T): Int { var n = 0; while (x is Int && n < 3) n++; return n }
inline fun <T> doubled(x: T): Any = when { x is Int -> x * 2; x is String && x.length > 1 -> x + x; else -> "no" }
inline fun <T> store(x: T): Any? { var y: Any? = x; if (y is Int) y = "changed"; return y }
inline fun <T> safe(x: T): Int { val n = x as? Int; return n ?: 0 }
inline fun <T> throwing(x: T): Int = if (x is Int) x else throw IllegalStateException("not an Int")
var log = ""
fun mark(s: String): String { log += s; return s }
class Box<T>(val v: T) { inline fun describe() = if (v is Int) "int box" else "box" }
fun <T> generic(a: T) = if (a is Double) "double" else "other"
sealed interface Sh { val a: Double }
class Ci(override val a: Double) : Sh
class Sq(override val a: Double) : Sh
inline fun <T : Sh> shape(s: T) = when (s) { is Ci -> "circle ${s.a}"; is Sq -> "square ${s.a}"; else -> "?" }
inline fun <T> right(k: Int, x: T): String = "${k > 1 && x is Int} ${k > 1 || x is Int} ${mark("k").length > k && x is Int} ${mark("l").length > k || x is Int}"
inline fun <T> divides(k: Int, x: T): String = "${10 / k > 1 || x is Int}"
inline fun <T> present(s: String?, x: T): String = "${s != null || x is Int} ${s != null && x is Int} ${s == null || x is String}"
fun main() {
    val d = 1.0; val i = 1
    if (eq<Any>(d, i)) println("no") else println("yes")
    if (!eq<Any>(d, i) && isDouble(d)) println("both") else println("not")
    if (isDouble(i)) { println("double") } else if (isDoubleLong(d)) { println("long") } else { println("neither") }
    println(if (isDouble(mark("m"))) 1 else 2)
    println(log)
    while (isDouble(i)) println("never")
    println("${listOf(1, "a").firstOf<String>()} ${listOf(1).firstOf<String>()} ${only<Int, Int>(3)} ${only<Int, String>("x")} ${isType<Int>("x")} ${isType<Int>(1)} ${isType<Any>(1)}")
    println("${show(1) { "f$it" }} ${show("s") { "f$it" }} ${show(true) { "f$it" }}")
    println("${nested(1.0)} ${nested(1)} ${nested("1")} ${nested<Any?>(null)} ${loop(1)} ${loop("a")}")
    println("${doubled(4)} ${doubled("ab")} ${doubled("a")} ${doubled(1.5)} ${store(1)} ${store("a")} ${safe(4)} ${safe("a")}")
    println(throwing(2))
    try { println(throwing("a")) } catch (e: IllegalStateException) { println(e.message) }
    println("${Box(1).describe()} ${Box("a").describe()} ${generic(1.0)} ${generic(1)}")
    println("${shape(Ci(1.0))} ${shape(Sq(2.0))} ${shape<Sh>(Ci(3.0))}")
    var v = 5
    println("${isDouble(v)} ${eq<Any>(v, "5")} ${isDouble(listOf(1.5).first())} ${isDouble(mark("x").length)} $log")
    v++
    println(v)
    log = ""
    println("${right(v, 1)} ${right(v, "a")} ${right(0, 1)} ${right(0, "a")} $log")
    if (v > 1 && isDouble(v)) println("a") else if (v > 1 || isDouble(1.5)) println("b") else println("c")
    println(try { divides(0, 1) } catch (e: ArithmeticException) { "by zero" })
    println("${divides(5, 1)} ${present("a", 1)} ${present(null, 1)}")
}
