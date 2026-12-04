// export mode (the .export marker): @GoName names the exported Go name, at the declaration and at every use; the sources of export_overload_unnamed and export_name_clash with the fix

import gokotlin.GoName

@GoName("ShowInt")
fun show(n: Int): String = "n:$n"

fun show(s: String): String = "s:$s"

@GoName("ParseUser")
fun parse(s: String, strict: Boolean): Int = if (strict) s.length * 2 else s.length

@GoName("Total")
var count = 0

@GoName("Shout")
fun String.loud(): String = uppercase() + "!"

class Counter(@GoName("Value") var n: Int) {
    @GoName("Bump")
    fun inc(): Int {
        n += 1
        return n
    }

    @GoName("Reset")
    fun clear() {
        n = 0
    }

    companion object {
        @GoName("MakeCounter")
        fun create(): Counter = Counter(10)
    }
}

@GoName("Tally")
var counter = 0

@GoName("Pt")
class Point(val x: Int, val y: Int) {
    @GoName("NewPtOnAxis")
    constructor(x: Int) : this(x, 0)

    @GoName("Sum")
    fun total(): Int = x + y
}

class Box<T>(val item: T) {
    @GoName("Mapped")
    fun <R> map(f: (T) -> R): Box<R> = Box(f(item))
}

interface Shape {
    @GoName("Area")
    fun area(): Int
}

class Square(val side: Int) : Shape {
    override fun area(): Int = side * side
}

object Registry {
    @GoName("Lookup")
    fun find(key: String): Int = key.length
}

fun main() {
    println(show(1) + show("a"))
    println(parse("abc", true) + parse("abc", false))
    count += 3
    counter += 4
    println(count + counter)
    println("hi".loud())
    val c = Counter.create()
    c.inc()
    println(c.n)
    c.clear()
    println(c.n)
    println(Point(2, 3).total() + Point(5).total())
    println(Box(2).map { it * 3 }.item)
    val s: Shape = Square(4)
    println(s.area())
    println(Registry.find("four"))
}
