// P-366: destructuring an `if` / `when` of functions with pair results declares the components before it in Go (`var a, b int`), so names and scopes
// matter: a condition, a `when` subject or an elvis jump that reads a variable of a component's name keeps the pair (Kotlin reads the outer one there); a
// parameter of a component's name is renamed (`a_1`); per-iteration variables in a loop, jumps in a branch, smart casts, a nullable Triple, a lambda.

fun split(n: Int): Pair<Int, Int> = n / 2 to n - n / 2
fun spread(n: Int): Pair<Int, Int> = Pair(n * 10, n * 100)
fun entry(s: String): Pair<String, Int>? = if ('=' in s) s.substringBefore('=') to s.substringAfter('=').toInt() else null

// a component named like a parameter that the condition reads
fun condName(a: Int): Int {
    val (a, b) = if (a > 0) split(a) else spread(a)
    return a * 1000 + b
}

// the subject of a `when` reads an outer variable of a component's name
fun subjName(n: Int): Int {
    val a = n
    run {
        val (a, b) = when (a) { 3 -> split(a); else -> spread(1) }
        return a * 1000 + b
    }
}

// the elvis jump reads an outer variable of a component's name
fun elvisName(l: String, c: Boolean): String {
    val k = "outer"
    run {
        val (k, v) = (if (c) entry(l) else null) ?: return k
        return "$k $v"
    }
}

// P-349 form: the elvis jump reads an outer variable of a component's name
fun elvisNamePlain(l: String): String {
    val k = "outer"
    run {
        val (k, v) = entry(l) ?: return k
        return "$k $v"
    }
}

// a var destructuring in a lambda, in a loop, captured per iteration
fun loops(): Int {
    val fs = ArrayList<() -> Int>()
    for (i in 0 until 3) {
        var (a, b) = if (i % 2 == 0) split(i) else spread(i)
        fs.add { a + b }
        a += 1
    }
    var t = 0
    for (f in fs) t = t * 100 + f()
    return t
}

// a branch that breaks / returns
fun jumps(xs: List<Int>): Int {
    var t = 0
    for (x in xs) {
        val (a, b) = if (x > 0) split(x) else if (x == 0) continue else break
        t += a * 10 + b
    }
    return t
}

// a smart cast in the branch
fun smart(x: Any): Int {
    val (a, b) = when (x) { is String -> split(x.length); is Int -> x to x; else -> spread(1) }
    return a + b
}

// Triple with a nullable Triple form
fun tri(i: Int): Triple<String, Int, Long>? = if (i > 0) Triple("t$i", i, i * 2L) else null
fun triForms(n: Int): String {
    val sb = StringBuilder()
    for (i in -1..n) {
        val (s, _, l) = (when { i == 2 -> Triple("two", 0, 0L); i < 0 -> null; else -> tri(i) }) ?: continue
        sb.append("$s/$l ")
    }
    return sb.toString()
}

// a destructuring in a lambda
fun inLambda(c: Boolean): Int {
    val f = { x: Int -> val (a, b) = if (c) split(x) else spread(x); a - b }
    return f(9)
}

// a component named like a parameter that nothing in the `if` reads (Go: the parameter's block is the body's)
fun paramName(a: Int, c: Boolean): Int {
    val (a, b) = if (c) split(4) else spread(4)
    return a + b
}

// `var` form of P-349 with a parameter's name
fun paramVar(a: Int): Int {
    var (a, b) = split(a)
    a += b
    return a
}

// an elvis jump that uses a component's name inside a branch of its own (conservatively kept)
fun elvisOwn(l: String): Int {
    val (k, v) = entry(l) ?: run { val k = 5; return k }
    return v + k.length
}

fun main() {
    println(paramName(1, true))
    println(paramName(1, false))
    println(paramVar(9))
    println(elvisOwn("x"))
    println(elvisOwn("ab=3"))
    println(condName(5))
    println(condName(-2))
    println(subjName(3))
    println(subjName(4))
    println(elvisName("a=1", true))
    println(elvisName("a=1", false))
    println(elvisName("x", true))
    println(elvisNamePlain("x"))
    println(elvisNamePlain("y=2"))
    println(loops())
    println(jumps(listOf(3, 0, 5, -1, 7)))
    println(smart("abcde"))
    println(smart(4))
    println(smart(2.0))
    println(triForms(3))
    println(inLambda(true))
    println(inLambda(false))
}
