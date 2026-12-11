// P-221 (Q568): an element of a `vararg` parameter (without a spread) is converted to the element type as any other argument: a box (`Int?`, a `*int`) given to a
// `vararg xs: Any?` or to a Go `...any` is its value or nil (`rt.AnyOrNil`), a nullable class reference a nil interface for null (`rt.IfaceOrNil`), an `Int` given to
// a `vararg xs: Int?` its box (`rt.Ptr`), a `Long` constant given to a Go `...any` an `int64`. A spread keeps the array's elements (P-219: a type parameter is `rt.Erase`).
import go.fmt.sprint
import go.fmt.sprintf

open class Shape

class Circle(val r: Int) : Shape()

fun takeAnyN(a: Any?): String = if (a is Int) "int" else if (a is Long) "long" else if (a == null) "null" else if (a is Circle) "circle" else "other"

fun vaN(vararg xs: Any?): String = xs.joinToString(" ") { takeAnyN(it) }

fun va(vararg xs: Any): String = xs.joinToString(" ") { takeAnyN(it) }

fun vaInts(vararg xs: Int?): String = xs.joinToString(" ") { if (it == null) "null" else "$it" }

fun vaShapes(vararg xs: Shape?): String = xs.joinToString(" ") { if (it == null) "null" else "shape" }

fun <T> vaT(vararg xs: T): String = xs.joinToString(" ") { takeAnyN(it) }

fun labelled(label: String, vararg xs: Any?): String = label + ": " + vaN(*xs)

fun maybe(x: Int): Int? = if (x > 0) x else null

fun maybeLong(x: Long): Long? = if (x > 0) x else null

fun maybeCircle(r: Int): Circle? = if (r > 0) Circle(r) else null

var calls = 0

fun counted(x: Int): Int? {
    calls++
    return maybe(x)
}

fun main() {
    val n = maybe(3)
    val none = maybe(0)
    val c = maybeCircle(0)
    val d = maybeCircle(1)
    val l = maybeLong(4L)
    // the ticket's forms
    println(vaN(n, 1))
    println(vaN(none, 1))
    println(sprint(n))
    // a nullable class reference, a null literal, a Long box
    println(vaN(c, d, null, l))
    println(labelled("x", n, none))
    // an `Int` and a box given to `vararg xs: Int?`; a nullable class to `vararg xs: Shape?`
    println(vaInts(1, n, none))
    println(vaShapes(c, d))
    // a generic vararg: the element type is the type argument
    println(vaT<Int?>(n, none, 2))
    println(vaT<Any?>(n, none, c, 7))
    // a spread mixed with elements (the slice path, unchanged)
    val arr = arrayOf<Any?>(5)
    println(vaN(n, *arr, none))
    // a spread alone keeps the array
    println(vaN(*arr))
    // each element is evaluated once, in order
    println(vaN(counted(1), counted(0), counted(2)) + " calls=" + calls)
    // a Go `...any`
    println(sprint(none))
    println(sprint(n, " ", 1))
    println(sprintf("%v %v %v %T %T", n, none, 3L, 3L, l))
    println(sprint(c, " ", d == null))
    // a non-null value stays as it is
    println(va(n!!, 2))
}
