// P-219 (Q567): a value of a type parameter `T` given where Kotlin expects `Any` / `Any?` (or another type whose Go type is `any`: `Comparable<*>?`) is Kotlin's
// `Any?` of it: a `T = Int?` holds the box `*int`, a `T = Circle?` holding null the typed nil `(*Circle)(nil)`, so the value is `rt.Erase(t)` (the value of a box,
// nil for any nil) as an argument, a local, a result, a property, a collection element, a vararg element, a tuple component, a lambda result, a function adapter.
// A `T` bounded by a class of the program stays `t` (never nil, never a box); `println(t)` and templates already read `t` through `rt.ToString`.
import go.fmt.sprint

open class Shape

class Circle(val r: Int) : Shape()

fun takeAny(a: Any): String = if (a is Int) "int" else if (a is Circle) "circle" else "other"

fun takeAnyN(a: Any?): String = if (a is Int) "int" else if (a == null) "null" else if (a is Circle) "circle" else "other"

fun <T> anyArg(t: T): String = if (t != null) takeAny(t) else "null"

fun <T> anyArgN(t: T): String = takeAnyN(t)

fun <T> local(t: T): String {
    val a: Any? = t
    return takeAnyN(a)
}

fun <T> result(t: T): Any? = t

fun <T> listed(t: T): String {
    val xs = listOf<Any?>(t, 1)
    return takeAnyN(xs[0])
}

fun <T> added(t: T): String {
    val xs = mutableListOf<Any?>()
    xs.add(t)
    val m = mutableMapOf<String, Any?>()
    m["k"] = t
    m.put("j", t)
    return takeAnyN(xs[0]) + " " + takeAnyN(m["k"]) + " " + takeAnyN(m["j"])
}

class Holder(var v: Any?)

fun <T> prop(t: T): String {
    val h = Holder(t)
    h.v = t
    return takeAnyN(h.v)
}

fun <T> paired(t: T): String {
    val p: Pair<Any?, Int> = Pair(t, 1)
    return takeAnyN(p.first)
}

// a tuple of a `T` widened to a tuple of `Any?` (a copy, component by component)
fun <T> pairWiden(p: Pair<T, Int>): Pair<Any?, Int> = p

fun <T> lam(t: T): String {
    val f: () -> Any? = { t }
    return takeAnyN(f())
}

fun <T> varargs(vararg xs: Any?): String = xs.joinToString(" ") { takeAnyN(it) }

fun <T> va(t: T): String = varargs<T>(t, 2)

fun <T> printed(t: T) {
    println(t)
    println("t=$t")
}

fun <T : Shape> bounded(t: T): String = takeAny(t)


fun <T> branches(t: T, c: Boolean): String {
    val a: Any? = if (c) t else 1
    val b: Any = t ?: "dflt"
    val w: Any? = when {
        c -> t
        else -> 0
    }
    val y: Any? = try { t } catch (e: Exception) { 0 }
    return takeAnyN(a) + " " + takeAnyN(b) + " " + takeAnyN(w) + " " + takeAnyN(y)
}

class Box<T>(val v: T) {
    fun asAny(): Any? = v
}

fun <T> legacy(t: T, xs: List<T?>): String {
    val n: T? = if (xs.isEmpty()) null else t
    return takeAnyN(n) + " " + takeAnyN(xs.firstOrNull())
}

fun <T> opt(t: T): String {
    val o: T? = t
    return takeAnyN(o)
}

fun <T : Any> nonNull(t: T): String = takeAny(t)

fun <U> viaDnn(u: U): String = if (u != null) nonNull(u) else "null"

fun <T> adapted(t: T): String {
    val f: () -> T = { t }
    val g: () -> Any? = f
    return takeAnyN(g())
}

fun <T : Comparable<*>?> comparableStar(t: T): String {
    val m = mutableMapOf<String, Comparable<*>?>()
    m["k"] = t
    val c: Comparable<*>? = t
    return takeAnyN(m["k"]) + " " + takeAnyN(c)
}

// a Go `...any` parameter
fun <T> goVa(t: T): String = sprint(t, 1)

// a `T` passed on as another type parameter is erased where it meets the `Any?`, once
fun <U> outer(u: U): String = anyArgN(u)

fun <T> reassigned(t: T): String {
    var a: Any? = t
    val first = takeAnyN(a)
    a = 21
    return first + " " + takeAnyN(a)
}

fun main() {
    println(anyArg<Int?>(3))
    println(anyArg<Int?>(null))
    println(anyArg<Circle?>(Circle(1)))
    println(anyArg<String>("x"))
    println(anyArgN<Int?>(3))
    println(anyArgN<String?>(null))
    println(anyArgN<Circle?>(null))
    println(anyArgN<Circle?>(Circle(2)))
    println(anyArgN<String>("s"))
    println(local<Int?>(3) + " " + local<Circle?>(null))
    println(takeAnyN(result<Int?>(4)) + " " + takeAnyN(result<Circle?>(null)))
    println(listed<Int?>(5) + " " + listed<Circle?>(null))
    println(added<Int?>(6))
    println(added<Circle?>(null))
    println(prop<Int?>(7) + " " + prop<Circle?>(null))
    println(paired<Int?>(8) + " " + paired<Circle?>(null))
    println(lam<Int?>(9) + " " + lam<Circle?>(null))
    println(va<Int?>(10) + " " + va<Circle?>(null))
    printed<Int?>(11)
    printed<Circle?>(null)
    println(bounded(Circle(3)))
    println(branches<Int?>(12, true) + " " + branches<Circle?>(null, true) + " " + branches<Int?>(null, false))
    println(takeAnyN(Box<Int?>(13).asAny()) + " " + takeAnyN(Box<Circle?>(null).asAny()) + " " + takeAnyN(Box(Circle(4)).asAny()))
    println(legacy<Int?>(14, listOf(15)) + " " + legacy<Circle?>(null, listOf<Circle?>(null)) + " " + legacy<Circle>(Circle(5), listOf()))
    println(opt<Int?>(16) + " " + opt<Circle?>(null) + " " + opt<Int>(17))
    println(viaDnn<Int?>(18) + " " + viaDnn<Int?>(null) + " " + viaDnn<Circle?>(Circle(6)))
    println(adapted<Int?>(19) + " " + adapted<Circle?>(null))
    println(comparableStar<Int?>(20) + " " + comparableStar<String?>(null))
    println(anyArgN<Any?>(22) + " " + anyArgN<Any?>(null) + " " + outer<Int?>(23) + " " + outer<Circle?>(null) + " " + outer("u"))
    println(reassigned<Int?>(24) + " " + reassigned<Circle?>(null))
    println(goVa<Int?>(25) + " " + goVa<Int>(26))
    println(takeAnyN(pairWiden<Int?>(Pair(27, 1)).first) + " " + takeAnyN(pairWiden<Circle?>(Pair(null, 1)).first) + " " + takeAnyN(pairWiden(Pair(Circle(7), 1)).first))
}
