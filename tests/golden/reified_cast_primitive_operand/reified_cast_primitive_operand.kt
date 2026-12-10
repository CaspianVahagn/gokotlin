// P-184 (Q517): a reified cast whose operand, after inlining, has the static type of a primitive, `String`, a nullable one or `Nothing?` (`null`).
// The static types decide: the same type is the value, `Any` is the value as an `any`, `null as T?` / `null as? T` is null; a cast that cannot
// succeed is a run-time assertion on the value as an `any` (`ClassCastException`, `NullPointerException` for `null as T`), a safe one is null.
class PingA(val n: Int)
interface Shape

class B<S>(val tag: S) {
    inline fun <reified T> safe(m: Any?): T? = m as? T

    inline fun <reified T> cast(m: Any?): T = m as T

    inline fun <reified T> nullableCast(m: Any?): T? = m as T?

    // the Go copy `B_isIt[S, T any]` tests an `int` for the type parameter: `rt.Is[T](x)`, no assertion on a non-interface value
    inline fun <reified T> isIt(x: Int): String {
        if (x is T) return "yes"
        return "no"
    }
}

inline fun <reified T> topLevel(m: Any?): T? = m as? T

inline fun <reified T> force(m: Any?): T = m as T

inline fun <reified T> nullableCast(m: Any?): T? = m as T?

inline fun <reified T> isA(m: Any?): Boolean = m is T

// not inline: the operand is a box or `null`, the target a type parameter (an `rt.Opt[T]`, P-177)
fun <T> pickN(x: Int?): T? = x as T?

fun <T> nul(): T? = null as T?

var calls = 0

fun next(): String {
    calls++
    return "n$calls"
}

fun boxed(n: Int): Int? = if (n > 0) n else null

fun attempt(what: String, f: () -> Any?) {
    try {
        val r = f()
        println(if (r == null) "$what = null" else "$what = $r")
    } catch (e: ClassCastException) {
        println("$what: ClassCastException")
    } catch (e: NullPointerException) {
        println("$what: NullPointerException")
    }
}

fun main() {
    val b = B<String>("b")
    // member forms
    println(b.safe<Int>("x"))
    println(b.safe<String>("s"))
    println(b.safe<Int>(4))
    println(b.nullableCast<PingA>(null))
    println(b.nullableCast<String>("t"))
    println(b.cast<Int>(5) + 1)
    println(b.isIt<Int>(3) + " " + b.isIt<String>(3))
    attempt("b.cast<Int>(\"x\")") { b.cast<Int>("x") }
    attempt("b.cast<PingA>(null)") { b.cast<PingA>(null) }
    // top-level forms
    println(topLevel<String>("s"))
    println(topLevel<Int>("x"))
    println(topLevel<Long>(1))
    println(topLevel<Int>('a'))
    println(topLevel<Any>(7))
    println(topLevel<PingA>("s"))
    println(topLevel<Shape>(1))
    println(topLevel<Int>(null))
    println(nullableCast<PingA>(null))
    println(nullableCast<Int>(null))
    println(nullableCast<Int>(3))
    println(force<String>("s").length)
    println(force<Boolean>(true))
    attempt("force<Int>(\"x\")") { force<Int>("x") }
    attempt("force<PingA>(null)") { force<PingA>(null) }
    attempt("nullableCast<Int>(\"x\")") { nullableCast<Int>("x") }
    // the result keeps its type: a safe cast to the same type is an `Int?`
    val i = topLevel<Int>(41)
    println(if (i != null) i + 1 else -1)
    val s = topLevel<String>("abc")
    println(s?.length)
    // the operand is evaluated once, also when the answer is known
    println(topLevel<Int>(next()))
    println(topLevel<String>(next()))
    println(calls)
    // nullable operands: null passes `as?` and `as T?`, `as T` throws
    val n = boxed(3)
    val none = boxed(0)
    println(topLevel<Int>(n))
    println(topLevel<Int>(none))
    println(topLevel<String>(n))
    println(nullableCast<Int>(none))
    attempt("force<Int>(none)") { force<Int>(none) }
    println(force<Int>(n) * 2)
    val t: String? = "q"
    println(topLevel<String>(t))
    println(b.safe<Int>(t))
    // type tests of the same operands
    println(isA<PingA>(null))
    println(isA<PingA?>(null))
    println(isA<PingA>("s"))
    println(isA<Int>(n))
    // the same operators written directly
    println(none is Int)
    println(n as? Any)
    println(t is String)
    println(pickN<Int>(5))
    println(pickN<Int>(none))
    println(nul<Int>())
}
