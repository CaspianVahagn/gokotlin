// P-177 (GK-048): `as? T` in an inline reified member of a generic class. The members are inlined at the calls (T and S substituted);
// their Go copies (`B_onCheck[S, T any]`, ...) keep the type parameters, where `T?` is an `rt.Opt[T]`.
class B<S>(val tag: S) {
    val fns = mutableListOf<(S, Any) -> String?>()

    inline fun <reified T> onCheck(noinline f: (S, T) -> String) {
        fns.add { s, m -> val t = m as? T; if (t != null) f(s, t) else null }
    }

    inline fun <reified T> onLet(noinline f: (S, T) -> String) {
        fns.add { s, m -> (m as? T)?.let { f(s, it) } }
    }

    inline fun <reified T> onElvis(noinline f: (S, T) -> String) {
        fns.add { s, m ->
            val t = m as? T ?: return@add null
            f(s, t)
        }
    }

    inline fun <reified T> onEqNull(noinline f: (S, T) -> String) {
        fns.add { s, m -> val t = m as? T; if (t == null) null else f(s, t) }
    }

    inline fun <reified T> onIs(noinline f: (S, T) -> String) {
        fns.add { s, m -> if (m is T) f(s, m) else null }
    }

    inline fun <reified T> onNested(noinline f: (S, T) -> String) {
        fns.add { s, m -> listOf(m).map { x -> (x as? T)?.let { t -> f(s, t) } }.first() }
    }

    inline fun <reified T, reified U> onPair(noinline f: (S, T, U) -> String) {
        fns.add { s, m ->
            val p = m as? Two
            val a = p?.a as? T
            val b = p?.b as? U
            if (a != null && b != null) f(s, a, b) else null
        }
    }

    // `T?` inside a function type: there `T?` stays the Go type `T` (ADR-0003), and `as? T` is `rt.AsOrNil`
    inline fun <reified T> onNullable(noinline f: (S, T?) -> String) {
        fns.add { s, m -> f(s, m as? T) }
    }

    inline fun <reified T> safe(m: Any?): T? = m as? T

    inline fun <reified T> nullableCast(m: Any?): T? = m as T?

    inline fun <reified T> force(m: Any): T = m as T

    inline fun <reified T> describe(m: Any, f: (S, T) -> String): String = (m as? T)?.let { f(tag, it) } ?: "$tag: not a match"

    // not inline: an unchecked `as? S` (a Kotlin warning) is the same `rt.AsOpt[S]`, tested against the type argument in Go
    fun pick(m: Any): S? = m as? S
}

class Router<K, V>(val key: K) {
    inline fun <reified T> route(m: Any, f: (K, T) -> V): V? = (m as? T)?.let { f(key, it) }
}

class PingA(val n: Int)
class PingB
class Two(val a: Any, val b: Any)

inline fun <reified T> topLevel(m: Any): String {
    val t = m as? T
    return if (t != null) "top: $t" else "top: null"
}

// a cast of a `T?` (an `rt.Opt[T]`) operand to a class
fun <T> textOf(x: T?): String = "${x as? String}"

fun main() {
    val b = B<String>("b")
    b.onCheck<PingA> { s, p -> "check $s ${p.n}" }
    b.onLet<PingA> { s, p -> "let $s ${p.n}" }
    b.onElvis<PingA> { s, p -> "elvis $s ${p.n}" }
    b.onEqNull<PingA> { s, p -> "eq $s ${p.n}" }
    b.onIs<PingA> { s, p -> "is $s ${p.n}" }
    b.onNested<PingA> { s, p -> "nested $s ${p.n}" }
    b.onPair<PingA, Int> { s, p, i -> "pair $s ${p.n} $i" }
    b.onNullable<PingA> { s, p -> "nullable $s ${p?.n}" }
    b.onCheck<Int> { s, i -> "int $s $i" }
    for (m in listOf<Any>(PingA(1), "no", 0, Two(PingA(2), 3))) {
        println(b.fns.mapNotNull { it("s", m) })
    }

    // the operands are `Any` values: a cast of a value whose static type is a primitive or `String` is Q517
    val a4: Any = PingA(4)
    val pb: Any = PingB()
    val x: Any = "x"
    val zero: Any = 0
    val none: Any? = null
    println(b.safe<PingA>(a4)?.n)
    println(b.safe<PingA>(pb)?.n)
    println(b.safe<Int>(x))
    println(b.safe<Int>(zero))
    println(b.nullableCast<PingA>(none)?.n)
    println(b.nullableCast<PingA>(a4)?.n)
    println(b.force<PingA>(a4).n)
    try {
        b.force<PingA>(pb)
    } catch (e: ClassCastException) {
        println("cce")
    }
    try {
        b.nullableCast<PingA>(x)
    } catch (e: ClassCastException) {
        println("cce nullable")
    }
    println(b.describe<PingA>(PingA(7)) { s, p -> "$s: ${p.n}" })
    println(b.describe<PingA>(PingB()) { s, p -> "$s: ${p.n}" })

    val r = Router<String, Int>("k")
    println(r.route<PingA>(PingA(8)) { k, p -> k.length + p.n })
    println(r.route<PingA>(x) { k, p -> k.length + p.n })

    println(topLevel<PingA>(pb))
    println(topLevel<String>(x))

    println(b.pick(x))
    println(textOf(3))
    println(textOf("w"))
}
