fun apply(f: (Int) -> Int, x: Int): Int = f(x)

fun twice(x: Int): Int = x * 2

fun runIt(f: () -> Unit) {
    f()
}

fun adder(n: Int): (Int) -> Int = { it + n }

fun compose(f: (Int) -> Int, g: (Int) -> Int): (Int) -> Int = { x -> g(f(x)) }

fun main() {
    val inc: (Int) -> Int = { it + 1 }
    println(inc(1))
    println(apply({ x -> x * 3 }, 4))
    println(apply(::twice, 5))
    runIt { println("unit lambda") }
    val add5 = adder(5)
    println(add5(10))
    println(compose(inc, ::twice)(3))
    val anon = fun(x: Int): Int { return x + 7 }
    println(anon(1))
    var f: (Int) -> Int = inc
    f = { it * it }
    println(f(6))
    val two: (Int, Int) -> Int = { a, _ -> a * 2 }
    println(two(4, 99))
    val nested = { a: Int -> { b: Int -> a + b } }
    println(nested(1)(2))
    println({ 42 }())
}
