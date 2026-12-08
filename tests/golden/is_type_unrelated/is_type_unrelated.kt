inline fun <reified T> isType(x: Any) = x is T

fun main() {
    val s = "x"
    println(isType<Int>(s))
    println(isType<String>(s))
    println(isType<Int>("x"))
}
