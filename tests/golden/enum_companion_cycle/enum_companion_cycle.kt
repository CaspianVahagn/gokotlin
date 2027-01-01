// P-886: entries whose lambdas read the entries again, and a companion that runs them: the tables are set before any code of the program runs
fun helper(i: Int): Int = if (i == 0) Op.A.ordinal + 5 else helper(i - 1)

val before = 3

enum class Op(val f: (Int) -> Int, val n: Int) {
    A({ helper(it) }, 1),
    B({ it + 2 }, before);

    companion object {
        init {
            println("START " + A.f(1) + B.n)
        }
    }
}

enum class Body(val f: (Int) -> Int) {
    A({ other(it) }),
    B({ it + 2 }) { override fun q() = 2 + f(1) };

    var c = 0

    init {
        c = ordinal + 7
    }

    open fun q() = f(3)

    companion object {
        init {
            println("START Body " + A.f(1))
        }
    }
}

fun other(i: Int): Int = Body.B.ordinal + i

fun main() {
    println("main")
    println(Op.A.f(2))
    println("${Op.B.f(2)} ${Op.B.n}")
    println(Body.B.q())
    println(Body.A.q())
    println(Body.A.c + Body.B.c)
}
