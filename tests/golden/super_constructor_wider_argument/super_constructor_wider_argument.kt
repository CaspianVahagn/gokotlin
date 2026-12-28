// P-786: the call of a super constructor whose argument is narrower than the type argument of the supertype: `initCell[any](..)`, only where Go infers another one
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area() = s * s }

open class Cell<out T>(val v: T)
class AnyCell(val k: Int) : Cell<Any>("k$k")
class AnyCell2(k: String) : Cell<Any>(k)
class ShapeCell(s: Sq) : Cell<Shape>(s)
class SumCell : Cell<Any> {
    constructor(k: String) : super(k)
    constructor(a: Int, b: Int) : super(a + b)
    constructor(s: Sq) : this("s${s.s}")
}

// the type argument that Go infers: no explicit one
class ConstCell : Cell<Any>("x")
class NullCell(n: Int?) : Cell<Any?>(n)
class BoxCell(n: Int) : Cell<Int?>(n)
open class Lazy<T>(val v: T?, val f: () -> T)
class LazyAny(k: String) : Lazy<Any>(k, { k + "!" })
class LazyNull : Lazy<Any>(null, { 1 })
open class Items<T>(val xs: List<T>)
class AnyItems(xs: List<String>) : Items<Any>(xs)

// two type parameters, one of them inferred right
open class Two<A, B>(val a: A, val b: B)
class IntAny(n: Int, k: String) : Two<Int, Any>(n, k)
class Named<T>(k: String, t: T) : Two<Any, T>(k, t)

// a vararg, a default argument, a secondary constructor of the base, an abstract base
open class Many<T>(vararg val xs: T)
class Mixed(a: Int, b: String) : Many<Any>(a, b)
open class Def<T>(val v: T, val n: Int = 5) { constructor(v: T, s: String) : this(v, s.length) }
class DefAny(k: String) : Def<Any>(k)
class DefSecond(k: Sq) : Def<Shape>(k, "abc")
abstract class Show<T>(val v: T) { abstract fun show(): String }
class ShowAny(val k: String) : Show<Any>(k) { override fun show() = "$k/$v" }

fun make(k: String): Cell<Any> = object : Cell<Any>(k) {}

fun main() {
    println(AnyCell(1).v); println(AnyCell2("z").v); println(ShapeCell(Sq(2)).v.area())
    println("${SumCell("a").v} ${SumCell(1, 2).v} ${SumCell(Sq(3)).v} ${SumCell(1, 2).v is Int}")
    println("${ConstCell().v} ${NullCell(1).v} ${NullCell(null).v == null} ${BoxCell(3).v}")
    val lazy = LazyAny("l"); println("${lazy.v} ${lazy.f()} ${LazyNull().v == null} ${LazyNull().f()} ${AnyItems(listOf("i")).xs}")
    println("${IntAny(1, "b").a + 1} ${IntAny(1, "b").b} ${Named("n", 3).a} ${Named("n", 3).b + 1}")
    println("${Mixed(1, "m").xs[1]} ${DefAny("d").v} ${DefAny("d").n} ${DefSecond(Sq(2)).v.area()} ${DefSecond(Sq(2)).n} ${ShowAny("w").show()}")
    println(make("mk").v)
}
