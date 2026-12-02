fun inner(n: Int): Int {
    if (n == 0) throw IllegalStateException("zero")
    return 10 / n
}

fun outer(n: Int): Int = inner(n)

fun main() {
    println("before")
    println(outer(0))
}
