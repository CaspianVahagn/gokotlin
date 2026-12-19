@file:Suppress("NOTHING_TO_INLINE")

package lib

// P-390 (Q907): defaults that call a private inline function of the library, called from another package (App.kt): the P-230 helper evaluates the inlined body

private fun close() = ">"
private inline fun wrap(s: String): String = "<" + s + close()
fun tagged(s: String, tag: String = wrap(s)) = tag

// a chain: a private inline function that calls another one
private inline fun inner(s: String) = "[" + s + close() + "]"
private inline fun outer(s: String) = inner(s) + inner(s.uppercase())
fun chained(s: String, t: String = outer(s)) = t

// a lambda argument, spliced into the private inline function
private val step = 10
private inline fun applyTwice(n: Int, f: (Int) -> Int): Int = f(f(n))
fun twice(n: Int, r: Int = applyTwice(n) { it + step }) = r

// a return that is not the last statement of the inlined body
private inline fun firstPositive(xs: List<Int>): Int {
    for (x in xs) if (x > step) return x
    return -1
}
fun firstOr(xs: List<Int>, d: Int = firstPositive(xs)) = d

// a default that runs code after the passed arguments
private var calls = 0
private inline fun count(tag: String): String {
    calls++
    println("default $tag #$calls")
    return tag + calls
}
fun order(a: String, b: String = count("b"), c: String) = "$a $b $c"

// a member and a constructor
class Shelf(private val n: Int) {
    private inline fun label(unit: String) = "$n$unit" + close()
    fun describe(s: String = label("cm")) = "shelf $s"
}
class Label(val text: String, val shown: String = wrap(text))

// generic, and reified
private inline fun <T> pick(xs: List<T>): T = xs[xs.size - 1]
fun <T> lastOf(xs: List<T>, d: T = pick(xs)): T = d
private inline fun <reified T> isA(x: Any) = x is T && close() == ">"
fun isString(x: Any, b: Boolean = isA<String>(x)) = b

// a private inline function that names nothing private: the default is copied, no helper
private inline fun plain(s: String) = "(" + s + ")"
fun paren(s: String, p: String = plain(s)) = p

// the same package keeps the copied default
fun local() = tagged("lib") + " " + chained("x")

// inlined into the program: the call of tagged is then one of another package
inline fun tagTwice(s: String) = tagged(s) + tagged(s)
