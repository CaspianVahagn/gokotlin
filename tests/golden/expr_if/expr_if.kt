fun sign(x: Int): String {
    val s = if (x > 0) "pos" else "neg"
    return s
}

fun classify(x: Int): String {
    val c = if (x < 0) "negative" else if (x == 0) "zero" else if (x < 10) "small" else "large"
    return c
}

fun early(c: Boolean): Int {
    val v = if (c) 7 else return -1
    return v + 1
}

fun pick(c: Boolean, a: Int, b: Int): Int = if (c) a else b

fun shout(msg: String) {
    // statement position: no temporary
    if (msg == "hi") println("hello") else println("other")
}

fun condIf(a: Int): Int {
    if (if (a > 5) true else false) return 1
    return 0
}

fun loop(): Int {
    var i = 0
    while (if (i < 3) true else false) {
        i = i + 1
    }
    return i
}

fun nested(a: Int, b: Int): Int {
    val r = if (a > 0) {
        val t = a * 2
        if (b > 0) t + b else t - b
    } else 0
    return r
}

fun main() {
    println(sign(5))
    println(sign(-5))
    println(classify(-3))
    println(classify(0))
    println(classify(4))
    println(classify(40))
    println(early(true))
    println(early(false))
    println(pick(true, 1, 2))
    println(pick(false, 1, 2))
    shout("hi")
    shout("x")
    println(condIf(9))
    println(condIf(1))
    println(loop())
    println(nested(3, 4))
    println(nested(3, -4))
    println(nested(-3, 4))
    println(1 + if (nested(1, 1) > 2) 10 else 20)
}
