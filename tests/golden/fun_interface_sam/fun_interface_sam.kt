fun interface Check {
    fun ok(x: Int): Boolean
}

fun interface Action {
    fun run()
}

fun interface Transform<T, R> {
    fun apply(value: T): R
}

class EvenCheck : Check {
    override fun ok(x: Int): Boolean = x % 2 == 0
}

fun count(xs: List<Int>, check: Check): Int {
    var n = 0
    for (x in xs) if (check.ok(x)) n++
    return n
}

fun twice(action: Action) {
    action.run()
    action.run()
}

fun <T, R> mapAll(xs: List<T>, t: Transform<T, R>): List<R> {
    val out = mutableListOf<R>()
    for (x in xs) out.add(t.apply(x))
    return out
}

fun main() {
    val positive = Check { it > 0 }
    println(positive.ok(3))
    println(positive.ok(-1))
    println(count(listOf(1, 2, 3, 4), EvenCheck()))
    println(count(listOf(-1, 2, -3, 4), positive))
    println(count(listOf(5, 6, 7), { it > 5 }))
    var hits = 0
    twice { hits++ }
    println(hits)
    val lenOf = Transform<String, Int> { it.length }
    println(lenOf.apply("kotlin"))
    println(mapAll(listOf("a", "bb", "ccc"), { s: String -> s.length * 2 }).joinToString(","))
    val f: (Int) -> Boolean = { it < 0 }
    val neg = Check(f)
    println(neg.ok(-5))
    val c: Check = Check { x -> x == 42 }
    println(c.ok(42))
}
