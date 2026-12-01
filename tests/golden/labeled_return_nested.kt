fun apply(f: (Int) -> Int, x: Int): Int = f(x)

fun outerReturns(n: Int): Int {
    // the outer function's own `return` is unaffected by what the nested lambdas return
    if (n < 0) return -1
    val f = outerLbl@{ a: Int ->
        val g = innerLbl@{ b: Int ->
            if (b > 10) return@innerLbl 10
            b
        }
        if (a == 0) return@outerLbl 0
        g(a) + 1
    }
    return f(n) + apply({ x -> if (x == 3) return@apply 30; x }, n)
}

fun main() {
    println(outerReturns(-4))
    println(outerReturns(0))
    println(outerReturns(3))
    println(outerReturns(50))
}
