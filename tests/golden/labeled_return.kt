fun apply(f: (Int) -> Int, x: Int): Int = f(x)

fun runIt(f: () -> Unit) {
    f()
}

fun outer(n: Int): Int {
    val double = lbl@{ x: Int -> if (x < 0) return@lbl 0; x * 2 }
    val r = apply({ x ->
        if (x > 100) return@apply 100
        x + 1
    }, n)
    return double(n) + r
}

fun main() {
    println(outer(-5))
    println(outer(7))
    println(apply({ x -> if (x > 100) return@apply 100; x + 1 }, 500))
    runIt {
        println("before")
        return@runIt
    }
    val stop = true
    runIt label@{
        println("one")
        if (stop) return@label
        println("not reached")
    }
    val anon = fun(x: Int): Int {
        if (x == 0) return -1
        return x
    }
    println(anon(0))
    println(anon(3))
    // a plain `return` of the enclosing function from a non-inline lambda does not exist in Kotlin; labeled returns of inline
    // lambdas (return@forEach, non-local return) are S2-01 and reported as unsupported until then
    println("done")
}
