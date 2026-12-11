// P-217 (Q564): a top-level property is declared at its own Go type where Go would otherwise give it the type of its initializer, by the rule of a local (P-211):
// a `var` of an `Iterable` / `Iterator` type is `var Kept rt.Iterable[int] = ...` (not the `rt.SliceIterable` of its first value), an interface of the program, an open
// class or a Go interface that the initializer's class only implements is `var Current Shape = NewCircle(1)` (`val` too, like a local), an `Any` holding a class
// `var Any any = ...`, an `Any` / `Any?` / `Comparable<*>` (Go's `any`) holding a value of another Go type `var AnyN any = Count`; a later assignment of another
// implementation compiles. A `val` of an `Iterable` and a property whose Go types agree keep `var X = ...`. Fields of a class and of an object are declared at their type anyway.
import go.io.Reader
import go.strings.newReader
import go.bytes.newBufferString

interface Shape {
    fun area(): Int
}

class Circle(val r: Int) : Shape {
    override fun area(): Int = 3 * r * r
}

class Square(val s: Int) : Shape {
    override fun area(): Int = s * s
}

open class Base {
    open fun who(): String = "base"
}

class Derived : Base() {
    override fun who(): String = "derived"
}

class CountIt(var n: Int) : Iterator<Int> {
    override fun hasNext(): Boolean = n > 0
    override fun next(): Int = n--
}

class Countdown(val from: Int) : Iterable<Int> {
    override fun iterator(): Iterator<Int> = object : Iterator<Int> {
        var n = from
        override fun hasNext(): Boolean = n > 0
        override fun next(): Int = n--
    }
}

var kept: Iterable<Int> = listOf()
var keptIt: Iterator<Int> = CountIt(7)
var current: Shape = Circle(1)
var maybe: Shape? = Circle(2)
var someBase: Base = Derived()
var any: Any = Circle(1)
val anyVal: Any = Square(3)
var cmp: Comparable<*> = 1
var reader: Reader = newReader("abc")
val fixed: Iterable<Int> = listOf(1, 2)
val shapeVal: Shape = Square(2)
var list: List<Int> = mutableListOf(1)
var count = 0
var name: String = "n"
val maybeN: Int? = 5
val maybeCircle: Circle? = null
var anyN: Any = count
val anyInt: Any = count
var cmpName: Comparable<*> = name
var anyS: Any? = name
var anyBox: Any? = maybeN
var fromNullable: Shape? = maybeCircle

class Holder {
    var xs: Iterable<Int> = listOf(1)
    var s: Shape = Circle(1)
}

object Registry {
    var items: Iterable<Int> = listOf(9)
    var s: Shape = Circle(2)
}

fun keep(xs: Iterable<Int>) {
    kept = xs
}

fun main() {
    println(kept.toList())
    keep(listOf(1, 2, 3))
    println(kept.toList())
    keep(Countdown(3))
    println(kept.toList())
    println(keptIt.next())
    keptIt = Countdown(2).iterator()
    println(keptIt.next())
    println(current.area())
    current = Square(3)
    println(current.area())
    println(current is Square)
    println(maybe?.area())
    maybe = null
    println(maybe?.area())
    maybe = Square(4)
    println(maybe?.area())
    println(someBase.who())
    someBase = Base()
    println(someBase.who())
    println(any is Circle)
    any = "text"
    println(any is Circle)
    println(any is String)
    println(anyVal is Square)
    println(cmp)
    cmp = "z"
    println(cmp)
    println(reader.read(ByteArray(2)))
    reader = newBufferString("xyz")
    println(reader.read(ByteArray(8)))
    println(fixed.toList())
    println(shapeVal.area())
    println(shapeVal is Square)
    println(list)
    list = listOf(4, 5)
    println(list)
    count++
    name += "!"
    println("$count $name")
    if (shapeVal is Square) println(shapeVal.s)
    Registry.items = Countdown(1)
    println(Registry.items.toList())
    Registry.s = Square(1)
    println(Registry.s.area())
    if (anyInt is Int) println(anyInt + 1)
    anyN = "s"
    println(anyN)
    cmpName = 4
    println(cmpName)
    anyS = 1
    println(anyS)
    println(anyBox is Int)
    anyBox = null
    println(anyBox)
    println(fromNullable == null)
    fromNullable = Square(6)
    println(fromNullable?.area())
    val h = Holder()
    h.xs = Countdown(2)
    println(h.xs.toList())
    h.s = Square(5)
    println(h.s.area())
}
