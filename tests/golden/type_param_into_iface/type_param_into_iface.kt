// P-222 (Q569): a value of a type parameter `T` given where Kotlin expects an interface of the program (`Named?`, an open class `Shape?`) is null there when `t` is
// null: a `T = Tag?` holding null is the typed nil `(*Tag)(nil)`, which Go would put into the interface as a non-nil value, and a `T = Label?` (a value class) is the
// box `*Label`, which `n is Label` misses. Such a value is `rt.Widen[Named](t)` (nil for any nil, the value of a box) as an argument, a local, a result, a property, a
// collection element, a branch, a lambda result, a function adapter, a tuple component. A `T` bounded by a class of the program stays `t` (never nil, never a box).
// A `List<T : Any>` widened to `List<Any>` (`rt.WidenList[any]`) holds Kotlin's `Any` of every element: the value of a box, not the box.
interface Named {
    fun name(): String
}

class Tag(val s: String) : Named {
    override fun name(): String = s
}

value class Label(val s: String) : Named {
    override fun name(): String = s
}

open class Shape

class Sq : Shape()

fun takeNamed(n: Named?): String = if (n == null) "null" else if (n is Label) "label" else "named"

fun takeShape(s: Shape?): String = if (s == null) "null" else if (s is Sq) "sq" else "shape"

fun takeAnyN(a: Any?): String = if (a is Int) "int" else if (a == null) "null" else if (a is Label) "label" else "other"

fun <T : Named?> namedArg(t: T): String = takeNamed(t)

fun <T : Named?> local(t: T): String {
    val n: Named? = t
    return takeNamed(n)
}

fun <T : Named?> result(t: T): Named? = t

class NHolder(var n: Named?)

fun <T : Named?> prop(t: T): String {
    val h = NHolder(t)
    val first = takeNamed(h.n)
    h.n = t
    return first + " " + takeNamed(h.n)
}

fun <T : Named?> listed(t: T): String {
    val xs = listOf<Named?>(t, Tag("x"))
    return takeNamed(xs[0])
}

fun <T : Named?> added(t: T): String {
    val xs = mutableListOf<Named?>()
    xs.add(t)
    val m = mutableMapOf<String, Named?>()
    m["k"] = t
    m.put("j", t)
    return takeNamed(xs[0]) + " " + takeNamed(m["k"]) + " " + takeNamed(m["j"])
}

fun <T : Named?> branches(t: T, c: Boolean): String {
    val a: Named? = if (c) t else Tag("e")
    val w: Named? = when {
        c -> t
        else -> null
    }
    val y: Named? = try { t } catch (e: Exception) { null }
    return takeNamed(a) + " " + takeNamed(w) + " " + takeNamed(y)
}

fun <T : Named?> lam(t: T): String {
    val f: () -> Named? = { t }
    return takeNamed(f())
}

fun <T : Named?> adapted(t: T): String {
    val f: () -> T = { t }
    val g: () -> Named? = f
    return takeNamed(g())
}

fun <T : Named?> paired(p: Pair<T, Int>): String {
    val q: Pair<Named?, Int> = p
    return takeNamed(q.first)
}

fun <T : Named?> reassigned(t: T): String {
    var n: Named? = Tag("r")
    n = t
    return takeNamed(n)
}

class Gen<T : Named?>(val v: T) {
    fun named(): Named? = v
}

// an open class of the program is a Go interface as well
fun <T : Shape?> shapeArg(t: T): String = takeShape(t)

// a class bound: never nil, never a box, `t` as it is
fun <T : Shape> shapeBounded(t: T): String = takeShape(t)

// a non-null interface bound may still get the box of a value class (the `U & Any` of a `U = Label?`)
fun <T : Named> nonNullNamed(t: T): String = takeNamed(t)

fun <U : Named?> viaDnnNamed(u: U): String = if (u != null) nonNullNamed(u) else "null"

// a `T?` that stays the Go type `T` (the declaration also uses `List<T?>`) holds null as a typed nil
fun <T : Named> legacy(t: T, xs: List<T?>): String {
    val n: T? = if (xs.isEmpty()) null else t
    return takeNamed(n) + " " + takeNamed(xs.firstOrNull())
}

// a `T?` of a generic declaration (an `rt.Opt`) given to an interface
fun <T : Named> optParam(t: T?): String = takeNamed(t)

// the smart cast of the interface variable back to `T` (`n = t`, then `n` is a `T`): the typed nil and the box again, not an assertion that panics
fun <T : Named?> reassignedT(t: T): String {
    var n: Named? = Tag("r")
    n = t
    return namedArg<T>(n)
}

fun <T> anyArgN(t: T): String = takeAnyN(t)

fun <T> reassignedAny(t: T): String {
    var a: Any? = 0
    a = t
    return anyArgN<T>(a) + " " + takeAnyN(a)
}

// an exception type is a Go interface as well
fun takeThrowable(e: Throwable?): String = if (e == null) "null" else "throwable"

fun <T : Exception?> exArg(t: T): String = takeThrowable(t)

// a `T` passed on as another type parameter meets the interface once
fun <U : Named?> outer(u: U): String = namedArg(u)

// a `List<T : Any>` widened to `List<Any>`
fun <T : Any> widen(xs: List<T>): List<Any> = xs

fun <U> viaDnn(u: U): String = if (u != null) takeAnyN(widen(listOf(u))[0]) else "null"

fun main() {
    println(namedArg<Tag?>(null) + " " + namedArg<Tag?>(Tag("a")) + " " + namedArg<Label?>(Label("l")) + " " + namedArg<Label?>(null) + " " + namedArg<Named?>(null) + " " + namedArg(Tag("b")))
    println(local<Tag?>(null) + " " + local<Tag?>(Tag("c")) + " " + local<Label?>(Label("l")))
    println(takeNamed(result<Tag?>(null)) + " " + takeNamed(result<Label?>(Label("l"))) + " " + (result<Tag?>(null) == null))
    println(prop<Tag?>(null) + " " + prop<Label?>(Label("l")))
    println(listed<Tag?>(null) + " " + listed<Label?>(Label("l")))
    println(added<Tag?>(null) + " " + added<Label?>(Label("l")))
    println(branches<Tag?>(null, true) + " " + branches<Label?>(Label("l"), true) + " " + branches<Tag?>(null, false))
    println(lam<Tag?>(null) + " " + lam<Label?>(Label("l")))
    println(adapted<Tag?>(null) + " " + adapted<Label?>(Label("l")))
    println(paired<Tag?>(Pair(null, 1)) + " " + paired<Label?>(Pair(Label("l"), 1)) + " " + paired(Pair(Tag("p"), 1)))
    println(reassigned<Tag?>(null) + " " + reassigned<Label?>(Label("l")))
    println(takeNamed(Gen<Tag?>(null).named()) + " " + takeNamed(Gen<Label?>(Label("l")).named()) + " " + takeNamed(Gen(Tag("g")).named()))
    println(shapeArg<Sq?>(null) + " " + shapeArg<Sq?>(Sq()) + " " + shapeArg<Shape?>(null))
    println(shapeBounded(Sq()) + " " + shapeBounded(Shape()))
    println(viaDnnNamed<Label?>(Label("l")) + " " + viaDnnNamed<Tag?>(Tag("d")) + " " + viaDnnNamed<Tag?>(null) + " " + nonNullNamed(Label("m")))
    println(legacy(Tag("q"), listOf<Tag?>(null)) + " " + legacy(Tag("q"), listOf()))
    println(outer<Tag?>(null) + " " + outer<Label?>(Label("l")) + " " + outer(Tag("u")))
    println(optParam<Tag>(null) + " " + optParam(Tag("o")) + " " + optParam<Label>(Label("l")))
    println(reassignedT<Tag?>(null) + " " + reassignedT<Label?>(Label("l")) + " " + reassignedT(Tag("v")))
    println(reassignedAny<Int?>(1) + " " + reassignedAny<Int?>(null) + " " + reassignedAny<Tag?>(null) + " " + reassignedAny<Label?>(Label("l")))
    println(exArg<IllegalStateException?>(null) + " " + exArg(IllegalStateException("x")))
    println(viaDnn<Int?>(1) + " " + viaDnn<Int?>(null) + " " + viaDnn<Label?>(Label("l")) + " " + viaDnn("s"))
}
