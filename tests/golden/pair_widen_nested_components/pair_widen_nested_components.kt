interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }

// P-192: a Pair / Triple widened to other type arguments converts each component the way Kotlin's covariance allows: a nested tuple is widened
// itself, a function gets an adapter, and a box (`Int?`, a `*int`) that goes into an `Any?` is its value (as for a single value), not the box.
fun nestedClass(p: Pair<Pair<Sq, String>, Int>): Pair<Pair<Shape, String>, Int> = p
fun fn(p: Pair<() -> Sq, Int>): Pair<() -> Shape, Int> = p
fun anyOf(p: Pair<Int?, String>): Pair<Any?, Any> = p

// a nested tuple whose own component needs the conversion
fun nestedBox(p: Pair<Pair<Int?, String>, Int>): Pair<Pair<Any?, String>, Int> = p

// a nullable tuple and a nullable function component
fun maybe(p: Pair<Int?, String>?): Pair<Any?, Any>? = p
fun maybeFn(p: Pair<(() -> Sq)?, Int>): Pair<(() -> Shape)?, Int> = p

// three components of three kinds
fun tri(t: Triple<Double?, (Int) -> Sq, Pair<Sq, Char?>>): Triple<Any?, (Int) -> Shape, Pair<Shape, Any?>> = t

// a tuple that is not a plain variable is evaluated once
var made = 0
fun make(n: Int?): Pair<Int?, String> { made++; return Pair(n, "made") }

// a nullable class that goes into an interface is a null interface for null; so is a type parameter that stands for a nullable type
fun nullables(p: Pair<Pair<Sq?, Long?>, Int>): Pair<Pair<Shape?, Any?>, Int> = p
fun <T> generic(p: Pair<T, Int?>): Pair<Any?, Any?> = p

// a value that goes into a box next to a box that goes into an `Any?`
fun mixed(p: Pair<Int, Int?>): Pair<Int?, Any?> = p

// a function returning a tuple
fun lazyPair(f: () -> Pair<Sq, Int>): () -> Pair<Shape, Int> = f

fun main() {
    println(nestedClass(Pair(Pair(Sq(2), "a"), 2)).first.first.area())
    println(fn(Pair({ Sq(3) }, 1)).first().area())
    val a = anyOf(Pair(5, "five"))
    println("${a.first is Int} ${a.first as Int + 1}")

    val n = anyOf(Pair<Int?, String>(null, "none"))
    println("${n.first == null} ${n.first is Int} ${n.second}")
    val nb = nestedBox(Pair(Pair(6, "six"), 1)).first.first
    println("${nb is Int} ${nb as Int * 2}")
    println(maybe(null) == null)
    println(maybe(Pair(8, "eight"))?.first is Int)
    println(maybeFn(Pair(null, 1)).first == null)
    println(maybeFn(Pair({ Sq(4) }, 1)).first?.invoke()?.area())
    val t = tri(Triple(1.5, { i: Int -> Sq(i) }, Pair(Sq(5), 'c')))
    println("${t.first is Double} ${t.second(6).area()} ${t.third.first.area()} ${t.third.second is Char}")
    val m: Pair<Any?, Any> = make(9)
    println("${m.first is Int} $made")
    val nl = nullables(Pair(Pair(null, null), 0)).first
    println("${nl.first == null} ${nl.second == null}")
    val nv = nullables(Pair(Pair(Sq(3), 4L), 0)).first
    println("${nv.first?.area()} ${nv.second is Long}")
    val g1 = generic<Sq?>(Pair(null, 1))
    println("${g1.first == null} ${g1.second is Int}")
    val g2 = generic(Pair("s", null))
    println("${g2.first is String} ${g2.second == null}")
    val mx = mixed(Pair(1, 2))
    println("${mx.first!! + 1} ${mx.second is Int}")
    println(lazyPair { Pair(Sq(7), 0) }().first.area())

    // the widening reads the function component once: a later assignment of the variable does not change the widened pair
    var fp = Pair({ Sq(1) }, 0)
    val wide: Pair<() -> Shape, Int> = fp
    fp = Pair({ Sq(10) }, 0)
    println("${wide.first().area()} ${fp.first().area()}")

    // a literal widened to other type arguments is made as the literal of the target type
    val lit: Pair<Any?, Shape> = Pair(5 as Int?, Sq(3))
    println("${lit.first is Int} ${lit.second.area()}")
    val boxed: Int? = 11
    val to: Pair<Any?, Any> = boxed to "eleven"
    println(to.first is Int)
    println(to.first)
    when (val x = anyOf(Pair(12, "x")).first) {
        is Int -> println("int ${x + 1}")
        else -> println("other")
    }
}
