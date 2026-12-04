// private overloads are mangled by their parameter types; public ones too in a normal build (export mode wants @GoName, P-37: export_overload_unnamed)
private fun parse(s: String): String = "str:$s"

private fun parse(n: Int): Int = n * 2

private fun parse(n: Int, m: Int): Int = n + m

private fun parse(): Int = 0

fun show(s: String): String = "s:$s"

fun show(n: Int): String = "n:$n"

private val shown = 1

private fun shown(): Int = 2

fun main() {
    println(parse("abc"))
    println(parse(21))
    println(parse(1, 2))
    println(parse())
    println(show("x"))
    println(show(7))
    println(shown + shown())
}
