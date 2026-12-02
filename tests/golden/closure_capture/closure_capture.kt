fun makeCounter(): () -> Int {
    var count = 0
    return {
        count++
        count
    }
}

fun add(a: Int, b: Int): Int = a * 10 + b

fun main() {
    var c = 0
    val inc = { c++ }
    inc()
    inc()
    println(c)

    // two closures share one variable
    var total = 0
    val plus = { n: Int -> total += n }
    val show = { println(total) }
    plus(3)
    plus(4)
    show()

    // each call of makeCounter has its own variable
    val a = makeCounter()
    val b = makeCounter()
    a()
    a()
    println(a())
    println(b())

    // Kotlin reads `c` before the call that changes it
    fun bump(): Int {
        c++
        return c
    }
    println(add(c, bump()))
    println(add(bump(), c))

    // Go 1.22 and Kotlin: every iteration has its own loop variable
    var last: () -> Int = { 0 }
    for (i in 1..3) {
        if (i == 2) last = { i }
    }
    println(last())
}
