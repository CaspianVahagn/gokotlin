// P-273: an inlined body with an early `return` (a jump out of `for { }`) that ends in an `if` / `when` whose every branch returns: the
// returns at the end are stores, and the `for { }` needs its `break` after them (it looped for ever)

enum class Color { RED, GREEN, BLUE }

// the repro: `if (c) return a else return b` at the end
inline fun pick(a: Boolean, c: Boolean): Int {
    if (a) return 1
    if (c) return 2 else return 3
}

fun p(a: Boolean, c: Boolean): Int = pick(a, c)

// a `when` with `else`, every branch returns
inline fun grade(n: Int): String {
    if (n < 0) return "negative"
    when {
        n == 0 -> return "zero"
        n < 10 -> return "small"
        else -> return "big"
    }
}

// a nested `if` in an `else`, as a block and as `else if`
inline fun nested(a: Boolean, c: Boolean, d: Boolean): Int {
    if (a) return 1
    if (c) return 2 else {
        println("not c")
        if (d) return 3 else return 4
    }
}

inline fun elseIf(a: Boolean, c: Boolean, d: Boolean): Int {
    if (a) return 1
    if (c) return 2 else if (d) return 3 else return 4
}

// an exhaustive `when` over an enum, no `else`
inline fun weight(skip: Boolean, c: Color): Int {
    if (skip) return 0
    when (c) {
        Color.RED -> return 10
        Color.GREEN -> return 20
        Color.BLUE -> return 30
    }
}

// a branch that throws: the other one completes, the loop needs its `break`
inline fun checked(a: Boolean, c: Boolean): Int {
    if (a) return 1
    if (c) return 2 else throw IllegalStateException("not c")
}

// every branch throws: the end cannot complete, no `break` after it
inline fun failing(a: Boolean, c: Boolean): Int {
    if (a) return 1
    if (c) throw IllegalStateException("c") else throw IllegalArgumentException("not c")
}

// no early `return`: the returns at the end are stores, no `for { }` at all
inline fun both(c: Boolean): Int {
    if (c) return 2 else return 3
}

// a lambda-taking inline function
inline fun choose(a: Boolean, f: () -> Boolean): String {
    if (a) return "a"
    if (f()) return "yes" else return "no"
}

// no value: the returns at the end only leave the block
inline fun say(a: Boolean, c: Boolean) {
    if (a) {
        println("say a")
        return
    }
    if (c) {
        println("say c")
        return
    } else {
        println("say not c")
        return
    }
}

// non-inline callers, so the conditions are parameters (constant arguments would fold the early `return` away)
fun g(n: Int): String = grade(n)
fun n(a: Boolean, c: Boolean, d: Boolean): Int = nested(a, c, d)
fun ei(a: Boolean, c: Boolean, d: Boolean): Int = elseIf(a, c, d)
fun w(skip: Boolean, c: Color): Int = weight(skip, c)
fun ch(a: Boolean, c: Boolean): Int = checked(a, c)
fun f(a: Boolean, c: Boolean): Int = failing(a, c)
fun s(a: Boolean, c: Boolean) = say(a, c)
fun bo(c: Boolean): Int = both(c) * 10 + both(!c)

fun counted(a: Boolean, answer: Boolean): String {
    var calls = 0
    val r = choose(a) { calls++; answer }
    return r + " " + calls
}

// the value used inside an expression, not as the result of the function
fun sum(a: Boolean, c: Boolean): Int = pick(a, c) + pick(a, !c) * 10

fun main() {
    println(p(false, true))
    println(p(false, false))
    println(p(true, false))
    println(g(-1) + " " + g(0) + " " + g(5) + " " + g(50))
    println(n(true, false, false) + n(false, true, false) * 10 + n(false, false, true) * 100 + n(false, false, false) * 1000)
    println(ei(true, false, false) + ei(false, true, false) * 10 + ei(false, false, true) * 100 + ei(false, false, false) * 1000)
    println(w(true, Color.RED) + w(false, Color.RED) + w(false, Color.GREEN) + w(false, Color.BLUE))
    println(ch(true, false) + ch(false, true))
    try {
        println(ch(false, false))
    } catch (e: IllegalStateException) {
        println("caught " + e.message)
    }
    println(f(true, true))
    try {
        println(f(false, true))
    } catch (e: IllegalStateException) {
        println("caught " + e.message)
    }
    try {
        println(f(false, false))
    } catch (e: IllegalArgumentException) {
        println("caught " + e.message)
    }
    println(counted(true, true) + ", " + counted(false, true) + ", " + counted(false, false))
    s(true, false)
    s(false, true)
    s(false, false)
    println(sum(false, true))
    println(sum(true, true))
    println(bo(true))
}
