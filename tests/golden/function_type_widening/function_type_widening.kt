// Q47 (P-17): function types are invariant Go func types; the frontend's widening becomes an adapter closure at the boundary,
// a nullable function type is a nilable func, a callable reference with an adapted signature is an adapter too.
interface Shape {
    fun area(): Int
}

class Circle(val r: Int) : Shape {
    override fun area(): Int = r * 3
}

class Button(var onClick: (() -> Unit)?) {
    fun press() {
        onClick?.invoke()
    }
}

fun makeCircle(): () -> Circle = { Circle(2) }

fun maybeCircle(): (() -> Circle)? = { Circle(4) }

fun useShape(f: () -> Shape): Int = f().area()

fun useAny(f: () -> Any): String = if (f() is Circle) "circle" else "other"

fun useCircleSink(f: (Circle) -> Int): Int = f(Circle(5))

fun orphan(f: (() -> Shape)?): String = if (f == null) "no shape" else "area " + f().area()

fun call(f: (() -> Unit)?) {
    f?.invoke()
    if (f == null) println("null f")
}

fun fallback(f: (() -> String)?): String {
    val g = f ?: { "default" }
    return g()
}

fun forced(f: (() -> String)?): String = f!!()

fun log(n: Int): Int {
    println("log $n")
    return n
}

fun withDefault(a: Int, b: Int = 5): Int = a + b

fun runUnit(f: (Int) -> Unit) {
    f(1)
}

fun runInt(f: (Int) -> Int): Int = f(2)

fun main() {
    val c = makeCircle()
    println(useShape(c))
    println(useShape(makeCircle()))
    println(useAny(makeCircle()))
    val g: () -> Any = { 1 }
    println(g())
    val sink: (Shape) -> Int = { it.area() }
    println(useCircleSink(sink))
    println(orphan(maybeCircle()))
    println(orphan(null))
    call(null)
    call { println("hi") }
    println(fallback(null))
    println(fallback { "given" })
    println(forced { "forced" })
    val b = Button(null)
    b.press()
    b.onClick = { println("clicked") }
    b.press()
    runUnit(::log)
    println(runInt(::withDefault))
    val none: (() -> Unit)? = null
    println(none == null)
}
