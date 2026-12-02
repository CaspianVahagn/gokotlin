// Regression: a call with an omitted default argument used to vanish from the generated Go (the whole statement was dropped).
fun f(a: Int = 1) = a

fun main() {
    println(f())
    println(f(7))
}
