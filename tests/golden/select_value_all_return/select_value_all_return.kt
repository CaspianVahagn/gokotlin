// P-836: a `select` with a type whose cases all return, throw or leave a loop, in the place of a value: `return`, `val`, argument, operand, branch
class Count(var n: Int)

fun chanOf(vararg xs: Int): Chan<Int> {
    val c = Chan<Int>(10)
    for (x in xs) c.send(x)
    return c
}

fun traced(n: Int): Int {
    println("traced $n")
    return n
}

fun add(a: Int, b: Int): Int = a + b

fun asReturn(ch: Chan<Int>): Int {
    return select<Int> { onReceive(ch) { return it } }
}

fun asBody(ch: Chan<Int>): Int = select<Int> {
    onReceive(ch) { return it }
    default { return -1 }
}

fun throwing(ch: Chan<Int>): Int {
    return select { onReceive(ch) { if (it > 1) return it else throw IllegalStateException("got $it") } }
}

fun asVal(ch: Chan<Int>): Int {
    val before = traced(1)
    val x: Int = select<Int> { onReceive(ch) { return it + before } }
    println("never $x")
    return x
}

fun asNothing(ch: Chan<Int>): Int {
    val x = select<Nothing> { onReceive(ch) { return it } }
}

// Kotlin evaluates what stands before the `select`, the call itself never happens
fun asArgument(ch: Chan<Int>): Int = add(traced(2), select<Int> { onReceive(ch) { return it } })

fun asOperand(ch: Chan<Int>): Int {
    println("sum ${traced(3) + select<Int> { onReceive(ch) { return it } }}")
    return 0
}

fun asBranch(ch: Chan<Int>, n: Int?): Int {
    val known = n ?: select<Int> { onReceive(ch) { return it } }
    return if (known > 5) select<Int> { onReceive(ch) { return it * known } } else known
}

fun assigned(ch: Chan<Int>): Int {
    val c = Count(0)
    c.n = select<Int> { onReceive(ch) { return it } }
    return c.n
}

fun inLoop(ch: Chan<Int>): Int {
    var sum = 0
    while (true) {
        val v = select<Int> {
            onReceive(ch) { sum += it; if (it == 9) break else continue }
            default { return -1 }
        }
        println("never $v")
    }
    return sum
}

fun inLambda(ch: Chan<Int>): List<Int> = listOf(10, 20).map { a ->
    select<Int> { onReceive(ch) { return@map it + a } }
}

fun nested(ch: Chan<Int>, second: Chan<Int>): Int {
    return select<Int> {
        onReceive(ch) { a -> return select<Int> { onReceive(second) { return a * 10 + it } } }
    }
}

fun inTry(ch: Chan<Int>): Int {
    return try {
        select<Int> { onReceive(ch) { error("got $it") } }
    } catch (e: IllegalStateException) {
        println(e.message)
        select<Int> { onReceive(ch) { return it } }
    } finally {
        println("finally")
    }
}

fun argument(ch: Chan<Int>, first: Boolean): Int {
    return select<Int> { onReceive(if (first) { println("first"); ch } else chanOf(0)) { return it } }
}

fun <T> generic(ch: Chan<T>, given: T?): T {
    val x = given ?: select<T> { onReceive(ch) { return it } }
    return x
}

fun main() {
    println(asReturn(chanOf(3)))
    println(asBody(chanOf(4)))
    println(asBody(chanOf()))
    println(throwing(chanOf(5)))
    try { throwing(chanOf(1)) } catch (e: IllegalStateException) { println(e.message) }
    println(asVal(chanOf(6)))
    println(asNothing(chanOf(7)))
    println(asArgument(chanOf(8)))
    println(asOperand(chanOf(9)))
    println(asBranch(chanOf(10), null))
    println(asBranch(chanOf(10), 4))
    println(asBranch(chanOf(10), 6))
    println(assigned(chanOf(11)))
    println(inLoop(chanOf(1, 2, 9)))
    println(inLoop(chanOf(1)))
    println(inLambda(chanOf(1, 2)))
    println(nested(chanOf(1), chanOf(2)))
    println(inTry(chanOf(1, 2)))
    println(argument(chanOf(12), true))
    println(generic(chanOf(13), null) + generic(chanOf(13), 1))
}
