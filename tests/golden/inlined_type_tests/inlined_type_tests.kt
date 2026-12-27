// P-663: `is`, `!is` and `when` on a type parameter that the inliner replaced: decided by the type of the argument, the ruled-out branch is gone
class P(val n: Int)
data class D(val n: Int)
interface S { val s: Int }
class Q(override val s: Int) : S
var calls = 0
fun <T> say(x: T): T { calls++; return x }
inline fun <T> kind(a: T) = if (a is Double) a + 1.0 else 0.0
inline fun <T> notKind(a: T): String { if (a !is Int) return "other"; return "int ${a + 1}" }
inline fun <T> name(a: T): String = when (a) { is Int -> "Int ${a + 1}"; is Double -> "Double ${a * 2}"; is String -> "String ${a.length}"; is Boolean -> "Boolean ${!a}"; is List<*> -> "List ${a.size}"; is S -> "S ${a.s}"; null -> "null"; else -> "else" }
inline fun <T> both(a: T, b: T) = a is Double && b is Double
inline fun <T> either(a: T, b: T) = a is Double || b is Int
inline fun <T> neither(a: T, b: T) = !(a is Double) && b !is Int
inline fun <T> number(a: T) = if (a is Number) a.toDouble() else -1.0
inline fun <T> comparable(a: T) = a is Comparable<*>
inline fun <T> chars(a: T) = a is CharSequence
inline fun <T> any(a: T) = a is Any
inline fun <T> firstIs(xs: List<T>) = xs[0] is Double
inline fun <T> countDoubles(xs: List<T>): Int { var n = 0; for (x in xs) if (x is Double) n += x.toInt(); return n }
inline fun <T> effect(f: () -> T) = if (f() is Double) "double" else "other"
inline fun <T> cast(a: T): Int = (a as? Int) ?: -1
inline fun <T, R> pick(a: T, f: (T) -> R): String { val r = f(a); return if (r is String) "s$r" else "o$r" }
inline fun <T> sum(a: T, b: T): String = if (a is Int && b is Int) "${a + b}" else if (a is String && b is String) a + b else "?"
fun main() {
    println("${kind(1.0)} ${kind(3)} ${kind("a")} ${kind(P(1))} ${kind<Any>(2.0)} ${kind<Any>(2)} ${kind<Double?>(null)} ${kind<Double?>(1.5)} ${kind<Int?>(3)}")
    println("${notKind(1)} ${notKind(1.0)} ${notKind("a")} ${notKind<Any>(4)} ${notKind(listOf(1))}")
    println("${name(1)} ${name(1.5)} ${name("abc")} ${name(true)} ${name(listOf(1, 2))} ${name(Q(4))} ${name<S>(Q(5))} ${name('c')} ${name(1L)} ${name<Any?>(null)} ${name<Any>(7)}")
    println("${both(1.0, 2.0)} ${both(1, 2)} ${both<Any>(1.0, 2)} ${either(1.0, 2.0)} ${either(1, 2)} ${either("a", "b")} ${neither(1.0, 1.0)} ${neither("a", "b")}")
    println("${number(1)} ${number(1.5f)} ${number("a")} ${number('c')} ${number<Any>(3L)} ${comparable(1)} ${comparable("a")} ${comparable(P(1))} ${comparable(true)} ${chars("abc")} ${chars(1)} ${any(1)} ${any<Int?>(null)}")
    println("${firstIs(listOf(1.0))} ${firstIs(listOf(1))} ${firstIs(listOf<Any>(1.0))} ${countDoubles(listOf(1.0, 2.0))} ${countDoubles(listOf(1))} ${countDoubles(listOf<Any>(1.0, 1))}")
    println("${effect { say(1) }} ${effect { say(1.0) }} ${effect { println("run"); "x" }} $calls")
    println("${cast(1)} ${cast(2.0)} ${cast("a")} ${cast<Any>(3)}")
    println("${pick(1) { "x" }} ${pick(1) { it + 1 }} ${pick("a") { it.length > 0 }}")
    println("${sum(1, 2)} ${sum("a", "b")} ${sum(1.0, 2.0)} ${sum<Any>(1, 2)} ${sum<Any>("a", 2)}")
    println("${kind(D(1))} ${name(D(1))}")
}
