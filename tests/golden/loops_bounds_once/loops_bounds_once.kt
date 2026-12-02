fun bound(n: Int): Int {
    println("bound")
    return n
}

fun start(n: Int): Int {
    println("start")
    return n
}

fun main() {
    // the bound is a call: evaluated once, not on every iteration
    for (i in 0..bound(2)) println(i)
    // first before last, even though the bound needs a temporary
    for (i in start(1)..bound(3)) println(i)
    // only the first element has an effect: it can stay in the loop header
    for (i in start(0) until 2) println(i)
    // a `var` bound is read once, the body's assignment does not shorten the loop
    var limit = 3
    for (i in 0 until limit) {
        limit = 1
        println(i)
    }
    for (i in bound(2) downTo start(0)) println(i)
    for (i in (0 until bound(3)).reversed()) println(i)
    // arithmetic on stable values is simply repeated
    val n = 4
    for (i in 0 until n - 1) println(i)
}
