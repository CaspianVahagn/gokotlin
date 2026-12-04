// export mode (the .export marker): an exported overload has no stable Go name (Show_Int, Show_String); private overloads keep the mangling and are fine

fun show(n: Int): String = "n:$n"

fun show(s: String): String = "s:$s"

private fun hide(n: Int): Int = n

private fun hide(s: String): Int = s.length

class Printer {
    fun print(n: Int): String = "n:$n"

    fun print(s: String): String = "s:$s"
}

class Point(val x: Int, val y: Int) {
    constructor(x: Int) : this(x, 0)
}

fun main() {
    println(show(1) + show("a") + hide(2) + hide("abc"))
    println(Printer().print(1) + Printer().print("b"))
    println(Point(1).y + Point(1, 2).y)
}
