inline fun twice(f: () -> Unit) {
    f()
    f()
}

inline fun clamp(x: Int, lo: Int, hi: Int): Int {
    if (x < lo) return lo
    if (x > hi) return hi
    return x
}

inline fun sumWith(a: Int, f: (Int) -> Int): Int {
    val base = f(a)
    return base + a
}

fun sideEffect(tag: String): Int {
    println(tag)
    return 2
}

fun main() {
    twice { println("x") }
    println(clamp(sideEffect("first"), 0, 3))
    println(clamp(-4, 0, 10))
    println(sumWith(sideEffect("arg")) { it * 2 })
    val k = 5
    println(sumWith(k) { v -> v + k })
    println(sumWith(3) { it + 1 } + sumWith(4) { it + 2 })
}
