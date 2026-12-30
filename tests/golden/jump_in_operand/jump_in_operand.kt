// P-842: `if (run { a = 3; true }) return a` inside an operand: the condition does something and is then `true`, so the operand has no value and nothing after it runs.
var log = ""
fun <T> say(n: String, v: T): T { log += n; return v }
fun two(a: Int, b: Int) = a * 10 + b

fun rightSide(x: Int?): Int {
    var a = 0
    val m = (x ?: (run { if (run { a = 3; true }) return a; a } % 1000)) + 1
    return m
}

fun mayGoOn(x: Int?, c: Boolean): Int {
    var a = 0
    val m = (x ?: (run { if (run { a = 3; c }) return a; a } % 1000)) + 1
    return m
}

fun secondArgument(): Int {
    var a = 0
    return two(say("1", 1), run { if (run { a = 3; true }) return a; a })
}

fun firstArgument(): Int {
    var a = 0
    return two(run { if (run { a = 4; true }) return a; a }, say("no", 1))
}

fun template(): String {
    var a = 0
    return "t ${say("2", 2)} ${run { if (run { a = 3; true }) return "r$a"; a }} ${say("no", 3)}"
}

fun sum(): Int {
    var a = 0
    a += run { if (run { a = 12; true }) return a; a }
    return a
}

fun withElse(x: Int?): Int {
    val q = (x ?: if (run { say("3", 1); true }) return 9 else 3) * 2
    return q
}

fun throwing(x: Int?): Int {
    val q = -(x ?: if (run { say("4", 1); true }) throw IllegalStateException("none") else 3)
    return q
}

fun branches(x: Int): Int {
    var a = 0
    val q = 1 + run { when { x > 3 -> return 1; run { a = 8; true } -> return a; x > 1 -> 5; else -> 6 } }
    return q
}

fun value(x: Int): Int {
    var a = 0
    val q = when { x > 3 -> 1; run { a = 3; true } -> x + a; x > 1 -> 5; else -> 7 }
    return q
}

fun literal(): Int {
    val q = 1 + run { if (true) return 1 else 3 }
    return q
}

fun doWhile(): Int {
    var a = 0
    val q = 1 + run { do { a++; if (a > 4) return a } while (run { say("5", 1); true }); a }
    return q
}

fun loop(xs: List<Int>): Int {
    var n = 0
    for (x in xs) {
        val q = (x.takeIf { it > 1 } ?: if (run { n++; true }) continue else 5) + 1
        n += q
    }
    return n
}

fun lambda(): Int {
    var a = 0
    val f = { 1 + run { if (run { a = 20; true }) return@run a; a } }
    return f()
}

fun main() {
    println("${rightSide(5)} ${rightSide(null)} ${mayGoOn(null, true)} ${mayGoOn(null, false)} ${mayGoOn(1, true)}")
    println("${secondArgument()} ${firstArgument()} ${template()} ${sum()}")
    println("${withElse(1)} ${withElse(null)} ${throwing(1)} ${branches(5)} ${branches(2)} ${value(5)} ${value(2)} ${literal()} ${doWhile()} ${loop(listOf(1, 2, 3))} ${lambda()}")
    try {
        throwing(null)
    } catch (e: IllegalStateException) {
        println("caught ${e.message}")
    }
    println(log)
    var a = 0
    val m = (emptyList<Int>().minOrNull() ?: (run { if (run { a = 3; true }) return; a } % 1000)) to 1.0
    println("not reached $m")
}
