// P-871: the two ways out of value_class_over_function_unsupported: a class without `value` (equal by identity), and an equals and hashCode of its own (the JVM reserves these for a value class)
class Handler(val run: (Int) -> Int) {
    operator fun invoke(x: Int) = run(x)
}

value class Same(val run: (Int) -> Int) {
    override fun equals(other: Any?) = other is Same && other.run(1) == run(1)
    override fun hashCode() = run(1)
}

fun apply(h: Handler, x: Int) = h(x)

fun main() {
    val h = Handler { it + 1 }
    println(apply(h, 2))
    println(h == h)
    println(h == Handler { it + 1 })
    println(setOf(h, h).size)
    println(Same { it } == Same { it * 1 })
    println(Same { it } == Same { it + 1 })
    println(setOf(Same { it }, Same { it * 1 }).size)
}
