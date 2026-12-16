fun sum(xs: List<Int>): Int {
    var s = 0
    for (x in xs) s += x
    return s
}

fun main() {
    println(sum(listOf(1, 2)))
}
