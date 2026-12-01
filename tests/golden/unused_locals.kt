fun sideEffect(): Int {
    println("side")
    return 7
}

fun other(n: Int) {
    // a loop variable that is never read, and a local written but never read
    var last = 0L
    for (i in 1..n) {
        last = 5L
    }
    val t: Long = 9
}

fun main() {
    val a = 1
    var b = 2
    b = 3
    val c = sideEffect()
    val used = 5
    println(used)
    other(2)
    println("ok")
}
