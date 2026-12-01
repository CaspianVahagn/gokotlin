fun a(): Int {
    println("a")
    return 1
}

fun b(): Int {
    println("b")
    return 2
}

fun d(): Int {
    println("d")
    return 3
}

fun g(x: Int, y: Int): Int = x * 10 + y

fun h(x: Int, y: Int, z: Int): Int = x * 100 + y * 10 + z

fun cond(c: Boolean): Boolean {
    println("cond")
    return c
}

fun main() {
    var c = true
    // a() must run before b() / d()
    println(g(a(), if (c) b() else d()))
    c = false
    println(g(a(), if (c) b() else d()))
    // two hoisted operands: both earlier operands keep their order
    println(h(a(), if (c) b() else d(), if (c) d() else b()))
    // a pure operand needs no temporary, the condition runs once and lazily
    var k = 5
    println(g(k, if (cond(true)) 7 else 8))
    // the variable read before the hoisted `if` sees the old value
    println(g(k, if (cond(true)) { k = 9; 7 } else 8))
    println(k)
    // later conditions of a chain run only when the earlier ones failed
    val v = if (cond(false)) 1 else if (cond(true)) 2 else 3
    println(v)
}
