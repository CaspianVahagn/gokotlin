// P-271: an `inline fun` with a `vararg` parameter. The inlined body reads the vararg argument as a Go slice (`_t1 := []string{"a", "b"}`); an empty call is an
// empty slice, a spread `*arr` a copy (`slices.Clone(arr)`: Kotlin's vararg array is always a new one), a vararg forwarded with `*xs` goes on as `xs...`.
import go.fmt.sprint

inline fun twice(vararg xs: String): Int = xs.size * 2

inline fun joined(vararg xs: String): String = xs.joinToString("+")

inline fun zeroFirst(vararg xs: Int): Int {
    xs[0] = 0
    return xs.sum()
}

fun sum(vararg xs: Int): Int {
    var total = 0
    for (x in xs) total += x
    return total
}

// forwarded to a Kotlin vararg function and to a Go variadic (`...any`)
inline fun sumTwice(vararg xs: Int): Int = sum(*xs) * 2

inline fun goSprint(vararg xs: Any?): String = sprint(*xs)

inline fun each(vararg xs: Int, block: (Int) -> Unit) {
    for (x in xs) block(x)
}

inline fun <reified T> countOf(vararg xs: Any?): Int = xs.count { it is T }

inline fun <T> firstOf(vararg xs: T): T = xs[0]

inline fun describe(vararg xs: Any?): String = xs.joinToString(" ") { if (it == null) "null" else it.toString() }

// a vararg of an inline function passed on to another one
inline fun outer(vararg xs: String): String = joined(*xs) + "/" + twice(*xs)

inline fun ignore(vararg xs: Int): Int = 7

inline fun nullables(vararg xs: Int?): Int = xs.count { it == null }

inline fun <reified T> listed(vararg xs: T): List<T> = xs.toList()

inline fun String.around(vararg xs: String): String = xs.joinToString(this)

// a vararg that is not the last parameter (the rest is named at the call)
inline fun labelled(vararg xs: Int, label: String): String = label + ":" + xs.size

fun <T> pick(a: T, b: T): T = firstOf(a, b)

inline fun withDefault(vararg xs: Int = intArrayOf(1, 2)): Int = xs.size

fun tag(s: String): String {
    println("eval $s")
    return s
}

fun maybe(x: Int): Int? = if (x > 0) x else null

fun main() {
    println(twice("a", "b"))
    println(twice())
    val arr = arrayOf("p", "q", "r")
    println(twice(*arr))
    println(joined("x", *arr, "y"))
    println(joined(tag("1"), *arrayOf(tag("2")), tag("3")))

    val ints = intArrayOf(5, 6, 7)
    println(zeroFirst(*ints))
    println(ints.contentToString())
    println(zeroFirst(1, 2, 3))

    println(sumTwice(1, 2, 3))
    println(sumTwice(*ints))
    println(goSprint("a", 1, null, "b"))

    each(1, 2, 3) { println(it * 10) }
    each { println("never") }
    var total = 0
    each(*ints) { total += it }
    println(total)

    println(countOf<String>("a", 1, "b", null))
    println(firstOf(4, 5))
    println(firstOf("s", "t"))
    println(describe(1, null, "s", maybe(3), maybe(0)))
    println(outer("m", "n"))
    // an unread vararg argument keeps the effects of its elements, in order
    println(ignore(tag("i").length, *intArrayOf(tag("j").length), 3))
    println(nullables(1, null, maybe(0), 4))
    println(listed("u", "v"))
    println("-".around("a", "b", "c"))
    println(labelled(1, 2, label = "n"))
    println(pick("first", "second"))
    println(twice(xs = arr))
    println(withDefault() + withDefault(9))
    // an Array<String> spread into a vararg of Any?: the widened copy is the new array
    println(describe(*arr))
}
