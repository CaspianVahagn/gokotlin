// P-428: a `vararg` that is not the last parameter is the plain Go slice parameter `tokens []string` in its place (a last one stays the Go variadic `...T`). The call
// passes the slice literal `[]string{"a", "b"}`, `[]string{}` for no elements (never nil), a spread `*xs` as for a last vararg (a copy where the callee may write to
// it), a mix the new slice `append([]string{"x"}, xs...)`. The builder-DSL shape: `fun row(vararg tokens: Style, onClick: (() -> Unit)? = null, block: () -> Unit)`.
fun row(vararg tokens: String, onClick: (() -> Unit)? = null, block: () -> Unit) {
    print("row[" + tokens.joinToString(",") + "]")
    if (onClick != null) onClick()
    block()
    println()
}

// a default that reads the vararg: the empty array of a call without elements is made at the call
fun sized(vararg xs: Int, n: Int = xs.size): Int = n * 10 + xs.sum()

// the callee writes to its vararg: a spread passes a copy (Q51)
fun zeroFirst(vararg xs: Int, label: String): String {
    if (xs.isNotEmpty()) xs[0] = 0
    return label + xs.contentToString()
}

// the vararg reaches a nullable array: a nil from a spread of an empty vararg (`*rest` below) must read as an empty array, not as null (P-325)
fun keep(vararg xs: Int, tag: String): String {
    val a: IntArray? = xs
    return tag + a!!.size
}

fun forward(vararg rest: Int): String = keep(*rest, tag = "fw")

// overloads: one with the vararg last (a Go variadic), one with it first (a slice parameter)
fun pick(vararg xs: Int): String = "last" + xs.size

fun pick(vararg xs: Int, flag: Boolean): String = "first" + xs.size + flag

// generic vararg
fun <T> firstOr(vararg xs: T, fallback: T): T = if (xs.isEmpty()) fallback else xs[0]

fun <T : Comparable<T>> maxOf2(vararg xs: T, min: T): T {
    var m = min
    for (x in xs) if (x > m) m = x
    return m
}

// a member, an extension, a constructor property
class Ui(val name: String) {
    fun col(vararg parts: String, block: Ui.() -> Unit) {
        println(name + ":col(" + parts.size + ")")
        block()
    }
}

fun Ui.label(vararg words: String, upper: Boolean) {
    val s = words.joinToString(" ")
    println(name + ":" + if (upper) s.uppercase() else s)
}

class Box(vararg val sizes: Int, val onOpen: () -> String) {
    fun open(): String = onOpen() + sizes.sum()
}

// nullable elements and Any
fun describe(vararg xs: Any?, sep: String): String = xs.joinToString(sep) { it?.toString() ?: "null" }

fun counter(): () -> Int {
    var n = 0
    return { ++n }
}

fun main() {
    row("a", "b") { print(" body") }
    row("c", onClick = { print(" click") }) { print(" body") }
    row { print(" empty") }
    val more = arrayOf("x", "y")
    row(*more) { print(" spread") }
    row("w", *more, "z") { print(" mixed") }
    row(*arrayOf<String>()) { print(" empty spread") }
    row(tokens = arrayOf("n1", "n2"), block = { print(" named") })

    println(sized())
    println(sized(1, 2, 3))
    println(sized(1, 2, n = 7))

    val arr = intArrayOf(5, 6, 7)
    println(zeroFirst(*arr, label = "z"))
    println(arr.contentToString())
    println(zeroFirst(label = "e"))

    println(forward())
    println(forward(1, 2))

    println(pick(1, 2))
    println(pick(1, 2, flag = true))
    println(pick(flag = false))

    println(firstOr("q", "r", fallback = "f"))
    println(firstOr(fallback = 9))
    println(maxOf2(3, 8, 5, min = 4))
    println(maxOf2(min = "m"))

    val ui = Ui("u")
    ui.col("p1", "p2") { label("hello", "world", upper = true) }
    ui.label(upper = false)

    println(Box(1, 2, 3) { "open:" }.open())
    println(Box { "none:" }.open())

    val n: Int? = null
    println(describe(1, null, n, "s", sep = "|"))

    // argument evaluation order: left to right, the vararg elements in their place
    val next = counter()
    println(describe(next(), next(), sep = "-" + next()))
}
