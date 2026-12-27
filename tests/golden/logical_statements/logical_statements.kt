// P-695: `a() && b()` and `a() || b()` as statements are `if`s; an operand that does nothing leaves no code. The output is JVM Kotlin's.
var n = 0
fun a(): Boolean { println("a"); return true }
fun b(): Boolean { println("b"); return false }
fun t(s: String): Boolean { println(s); n++; return n % 2 == 0 }

class C(var flag: Boolean) { val v = true; fun go() { flag && a(); a() && flag; a() || v } }
var top = true

fun plain(x: Boolean, y: Boolean) {
    x && y
    x || y
    x && a()
    x || a()
    a() && x
    b() || y
}

fun last() { a() && b() }
fun expr(): Unit { b() || a() }
fun block(x: Int) {
    if (x > 0) a() && a() else b() || b()
    when (x) {
        1 -> a() && b()
        2 -> b() || a()
        else -> println("e")
    }
    for (i in 0..1) i == 0 && a()
    var k = 0
    while (k < 2) { k++; k == 1 || b() }
    try { a() && b() } finally { a() || b() }
    run { a() && b() }
    val f = { a() && b() }
    f()
    val g: () -> Unit = { b() || a() }
    g()
    listOf(1, 2).forEach { it > 1 && a() }
}

fun nested(x: Int, y: Int) {
    a() && b() && a()
    a() || b() || a()
    b() && a() || a()
    a() && (b() || a())
    x < y || a()
    x == 1 || a()
    x != 1 || a()
    !a() || b()
    t("p") && t("q") || t("r") && t("s")
    (t("p") || t("q")) && (t("r") || t("s"))
    x > 0 && y / x > 0
}

fun types(x: Any, s: String?) {
    x is String && a()
    x !is String || println(x.length).let { a() }
    x is String && x.length > 0 && a()
    s != null && s.length > 1 && a()
    s == null || println(s.length).let { true }
    a() && x is String
    val l = mutableListOf(1)
    l.size == 1 && l.add(2)
    l.add(3) && a()
    println(l)
}

fun jumps(x: Boolean): Int {
    x || return 1
    a() && return 2
    return 3
}

fun main() {
    a() && a(); a() || a()
    C(true).go()
    plain(true, false)
    plain(false, true)
    last()
    expr()
    block(1); block(2); block(0)
    nested(0, 1); nested(1, 0)
    types("ab", "cd"); types(1, null)
    println(jumps(true)); println(jumps(false))
    top && a()
    a() && top
    run { a() && b() }
}
