// the sources of export_overload_unnamed and export_name_clash build as they always did when the export check is off: Show_Int, Show_String, Counter_2 (ADR-0030 #3: no new errors in a normal build)

fun show(n: Int): String = "n:$n"

fun show(s: String): String = "s:$s"

class Printer {
    fun print(n: Int): String = "n:$n"

    fun print(s: String): String = "s:$s"
}

class Point(val x: Int, val y: Int) {
    constructor(x: Int) : this(x, 0)
}

class Counter(var n: Int)

var counter = 0

fun main() {
    println(show(1) + show("a"))
    println(Printer().print(1) + Printer().print("b"))
    println(Point(1).y + Point(1, 2).y)
    counter += 1
    println(counter + Counter(2).n)
}
