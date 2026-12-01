fun counting(n: Int) {
    for (i in 0 until n) println(i)
    for (i in 1..n) println(i)
    for (i in 0..<n) println(i)
}

fun down(n: Int) {
    for (i in n downTo 0) println(i)
    for (i in 10 downTo 0 step 2) println(i)
    for (i in 0..10 step 4) println(i)
    for (i in 0 until n step 3) println(i)
}

fun backwards(n: Int) {
    for (i in (1..3).reversed()) println(i)
    for (i in (0 until n).reversed()) println(i)
    for (i in (5 downTo 3).reversed()) println(i)
}

fun letters() {
    for (c in 'a'..'e') println(c.code)
    for (c in 'a' until 'd') println(c.code)
}

fun longs(n: Long) {
    var total = 0L
    for (i in 1L..n) total = total + i
    println(total)
}

fun empty() {
    for (i in 5..1) println(i)
    for (i in 3 until 3) println(i)
    for (i in 0 downTo 5) println(i)
}

fun sum(n: Int): Int {
    var s = 0
    for (i in 1..n) {
        if (i % 2 == 0) continue
        if (i > 9) break
        s += i
    }
    return s
}

fun table(n: Int) {
    for (i in 1..n) {
        for (j in i..n) {
            println(i * 10 + j)
        }
    }
}

fun whileLoops() {
    var i = 0
    while (i < 3) {
        println(i)
        i++
    }
    do {
        i--
        println(i)
    } while (i > 0)
    var k = 10
    do {
        val half = k / 2
        k = half
    } while (half > 2)
    println(k)
}

fun main() {
    counting(3)
    down(7)
    backwards(3)
    letters()
    longs(4L)
    empty()
    println(sum(20))
    table(2)
    whileLoops()
}
