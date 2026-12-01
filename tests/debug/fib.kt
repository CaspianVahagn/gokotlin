fun fib(n: Int): Int {
    if (n < 2) return n
    val prev = n - 1
    return fib(prev) + fib(n - 2)
}

fun main() {
    var i = 0
    while (i < 10) {
        println(fib(i))
        i = i + 1
    }
}
