// P-294: a local of type `Unit` is no Go variable. Its initializer runs as a statement where the declaration was (once, in order), a read is the value
// `Unit`, a store `x = f()` is the call `f()`.

fun work(s: String) {
    println("work $s")
}

fun cond(s: String): Boolean = s.length < 5

fun locals(s: String) {
    val a = work("a")
    var b = work("b")
    if (cond(s)) b = work("b2")
    println(a)
    println("b=$b")
}

fun branches(s: String) {
    val w = if (cond(s)) work("then") else work("else")
    val t: Unit = try {
        work("try")
        if (!cond(s)) throw IllegalStateException(s) else work("checked")
    } catch (e: IllegalStateException) {
        work("catch ${e.message}")
    }
    val any: Any = w
    println(any)
    println(t)
}

fun captured() {
    var u = Unit
    val f = { u = work("captured") }
    f()
    println(u)
    val g: () -> Unit = {
        val inner = work("inner")
        println("inner=$inner")
    }
    g()
}

fun unitAsAny(): Any {
    val u = work("value")
    return u
}

fun main() {
    locals("ok")
    locals("too long")
    branches("ok")
    branches("too long")
    captured()
    println(unitAsAny())
}
