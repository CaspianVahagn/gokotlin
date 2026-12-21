// P-440: a range val that is also used as a value is not rewritten, not even its `for`: the loop keeps the diagnostic of a range in a variable
fun show(x: Any) = println(x)

fun main() {
    val r = 1..3
    for (i in r) println(i)
    show(r)
}
