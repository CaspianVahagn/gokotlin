// P-261 (GK-104): a `when` that Kotlin sees as exhaustive only through what an earlier `return` ruled out keeps the frontend's synthetic `else`,
// which is `default: panic(rt.NewNoWhenBranchMatchedException(nil, nil))`
enum class Screen { A, B, C }

// the GK-104 example: `return when`, the entry C ruled out
fun label(s: Screen): String {
    if (s == Screen.C) return "c"
    return when (s) {
        Screen.A -> "a"
        Screen.B -> "b"
    }
}

// as a statement
fun show(s: Screen) {
    if (s == Screen.A) return
    when (s) {
        Screen.B -> println("show b")
        Screen.C -> println("show c")
    }
}

// as a value that is stored, and as an argument
fun code(s: Screen): Int {
    if (s == Screen.B || s == Screen.C) return 0
    val n = when (s) {
        Screen.A -> 10
    }
    println("code " + when (s) { Screen.A -> "of a" })
    return n + 1
}

// a nullable subject: null ruled out (normal exhaustiveness after the smart cast), then null and an entry
fun nullable(s: Screen?): String {
    if (s == null) return "none"
    return when (s) {
        Screen.A -> "na"
        Screen.B -> "nb"
        Screen.C -> "nc"
    }
}

fun nullableEntry(s: Screen?): String {
    if (s == null || s == Screen.B) return "none or b"
    return when (s) {
        Screen.A -> "na"
        Screen.C -> "nc"
    }
}

// a `null` branch makes it an `if` chain: the `else` panics after it
fun maybe(s: Screen?): String {
    if (s == Screen.B || s == Screen.C) return "b or c"
    return when (s) {
        null -> "null"
        Screen.A -> "a"
    }
}

// ruled out by `continue` in a loop, the value an operand of `+=`
fun weigh(xs: List<Screen>): Int {
    var n = 0
    for (s in xs) {
        if (s == Screen.C) continue
        n += when (s) {
            Screen.A -> 1
            Screen.B -> 2
        }
    }
    return n
}

// a sealed interface with one subtype ruled out by `is`
sealed interface Shape
class Circle(val r: Int) : Shape
class Square(val side: Int) : Shape
object Dot : Shape

// private: the JVM checks a parameter of a non-private function for null before the body runs
private fun area(s: Shape): Int {
    if (s is Dot) return 0
    return when (s) {
        is Circle -> 3 * s.r * s.r
        is Square -> s.side * s.side
    }
}

// a sealed class, as a statement, two subtypes ruled out
sealed class Event
class Click(val x: Int) : Event()
class Key(val c: Char) : Event()
class Scroll(val dy: Int) : Event()

private fun handle(e: Event) {
    if (e is Key) return
    if (e is Scroll) { println("scroll ${e.dy}"); return }
    when (e) {
        is Click -> println("click ${e.x}")
    }
}

// a Boolean subject is not exhaustive through an earlier `return` for Kotlin 2.4 ("Add the 'true' branch"); with both branches its `else` is dropped
fun yesNo(b: Boolean): String {
    if (b) return "yes"
    return when (b) {
        false -> "no"
        true -> "never"
    }
}

fun flag(b: Boolean) {
    when (b) {
        true -> println("on")
        false -> println("off")
    }
}

// an unchecked cast lets a null through to a non-null type (Shape? and Shape are one Go type): no branch matches, the `else` throws
class Holder<T>(val value: T)

@Suppress("UNCHECKED_CAST")
fun <T> nonNull(h: Holder<T?>): Holder<T> = (h as Any) as Holder<T>

// in a lambda
val describe: (Screen) -> String = { s ->
    if (s == Screen.A) "first"
    else when (s) {
        Screen.B -> "second"
        Screen.C -> "third"
    }
}

fun main() {
    for (s in Screen.entries) println(label(s))
    for (s in Screen.entries) show(s)
    for (s in Screen.entries) println(code(s))
    println(nullable(null))
    for (s in Screen.entries) println(nullable(s))
    for (s in Screen.entries) println(nullableEntry(s))
    println(nullableEntry(null))
    println(maybe(null) + " " + maybe(Screen.A) + " " + maybe(Screen.B))
    println(weigh(Screen.entries + Screen.entries))
    println(area(Circle(2)) + area(Square(3)) + area(Dot))
    handle(Click(4))
    handle(Key('k'))
    handle(Scroll(-1))
    println(yesNo(true) + " " + yesNo(false))
    for (s in Screen.entries) println(describe(s))
    flag(true)
    flag(false)
    val ghost: Shape = nonNull(Holder<Shape?>(null)).value
    try {
        println(area(ghost))
    } catch (e: NoWhenBranchMatchedException) {
        println("caught ${e.message}")
    }
    val nobody: Event = nonNull(Holder<Event?>(null)).value
    try {
        handle(nobody)
    } catch (e: RuntimeException) {
        println("caught ${e is NoWhenBranchMatchedException} ${e.message}")
    }
}
