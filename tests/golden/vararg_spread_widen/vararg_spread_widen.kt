// P-224 (Q570): a spread `*arr` whose Go element type differs from the vararg's is a copy of the array in a slice of the vararg's element type: a box (`Int?`)
// into `Any?` / a Go `...any` is its value or nil (`rt.WidenList[any]`), a class into an interface the interface value (a nil pointer the nil interface), a
// value into a box `rt.PtrList`. The same in a spread mixed with elements and in `arrayOf`. An array of the vararg's own Go type stays the array (Q51 copy rules).
import go.fmt.sprint

interface Named {
    fun name(): String
}

interface Titled : Named {
    fun title(): String
}

open class Shape

class Circle(val r: Int) : Shape()

class Book(val t: String) : Titled {
    override fun name(): String = "book"

    override fun title(): String = t
}

value class Label(val s: String) : Named {
    override fun name(): String = s
}

enum class Color { RED, GREEN }

fun takeAnyN(a: Any?): String =
    if (a is Int) "int" else if (a == null) "null" else if (a is Circle) "circle" else if (a is Label) "label" else if (a is String) "string" else "other"

fun vaN(vararg xs: Any?): String = xs.joinToString(" ") { takeAnyN(it) }

fun texts(vararg xs: Any?): String = xs.joinToString(" ") { "$it" }

fun va(vararg xs: Any): String = xs.joinToString(" ") { takeAnyN(it) }

fun vaInts(vararg xs: Int?): String = xs.joinToString(" ") { if (it == null) "null" else "$it" }

fun vaShapes(vararg xs: Shape?): String = xs.joinToString(" ") { if (it == null) "null" else if (it is Circle) "circle" else "shape" }

fun vaNamed(vararg xs: Named?): String = xs.joinToString(" ") { if (it == null) "null" else if (it is Label) "label:" + it.name() else it.name() }

fun <T> vaT(vararg xs: T): String = xs.joinToString(" ") { takeAnyN(it) }

fun <T> vaTN(vararg xs: T?): String = xs.joinToString(" ") { takeAnyN(it) }

// a type parameter's array into `Any?`, and into an interface of its bound
fun <T> forwardT(vararg xs: T): String = vaN(*xs)

fun <T : Named> forwardNamed(vararg xs: T): String = vaNamed(*xs)

// passes its array on (Q51: the caller copies a spread of the same Go type, a converted one is a copy already)
fun passOn(vararg xs: Any?): String {
    val ys = xs
    return ys.joinToString(" ") { takeAnyN(it) }
}

fun sum(vararg xs: Int): Int = xs.sum()

fun main() {
    val arr = arrayOf<Int?>(3, null)
    // the ticket's forms
    println(vaN(*arr))
    println(sprint(*arr))
    // non-null values into `Any` / `Any?` and into boxes
    val ints = arrayOf(1, 2)
    println(vaN(*ints))
    println(va(*ints))
    println(vaInts(*ints))
    println(sprint(*ints))
    // strings and enums, boxed or not
    val words = arrayOf<String?>("a", null)
    println(vaN(*words))
    println(sprint(*words))
    val colors = arrayOf<Color?>(Color.GREEN, null)
    println(texts(*colors))
    // classes into an open class / `Any?`, a nil pointer is the nil interface
    val circles = arrayOf(Circle(1), Circle(2))
    println(vaShapes(*circles))
    val maybeCircles = arrayOf<Circle?>(Circle(1), null)
    println(vaShapes(*maybeCircles))
    println(vaN(*maybeCircles))
    // an interface into its super-interface, a value class (and its box) into an interface it implements
    val books = arrayOf<Titled?>(Book("b"), null)
    println(vaNamed(*books))
    val labels = arrayOf(Label("a"))
    println(vaNamed(*labels))
    val maybeLabels = arrayOf<Label?>(Label("b"), null)
    println(vaNamed(*maybeLabels))
    println(vaN(*maybeLabels))
    // generic varargs: the element type is the type argument
    println(vaT<Any?>(*arr))
    println(vaT(*arr))
    println(vaTN<Int?>(*arr))
    println(forwardT(1, null))
    println(forwardNamed(Label("c"), Book("d")))
    // a converted spread is not cloned again; the array is not changed
    println(passOn(*arr))
    println(arr.joinToString(" ") { takeAnyN(it) })
    // a spread of the vararg's own Go type is the array as before
    val nums = intArrayOf(1, 2, 3)
    println(sum(*nums))
    val anys = arrayOf<Any?>(4, null)
    println(vaN(*anys))
    // a spread mixed with elements, and in arrayOf
    println(vaN(1, *arr, 2))
    println(vaN(*arr, *ints))
    println(vaT<Any?>(1, *arr))
    val all = arrayOf<Any?>(*arr, "s")
    println(vaN(*all))
    // empty arrays
    val none = arrayOf<Int?>()
    println("[" + vaN(*none) + "]")
}
