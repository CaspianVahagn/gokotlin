// P-871: Kotlin compares a function value by identity, which the generated equals of a value class cannot do in Go: one message, not one per use
value class Handler(val run: (Int) -> Int) {
    operator fun invoke(x: Int) = run(x)
}

fun apply(h: Handler, x: Int) = h(x)

fun main() {
    val h = Handler { it + 1 }
    println(apply(h, 2))
    println(h == h)
}
