inline fun <reified T> isT(x: Any) = x is T

fun main() {
    val v: Any = "kotlin"
    println(isT<String>(v))
    println(isT<Int>(v))
}
