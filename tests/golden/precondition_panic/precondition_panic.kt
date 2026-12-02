fun check2(x: Int) {
    check(x > 10) { "too small: " + x }
}

fun main() {
    println("start")
    check2(3)
    println("unreachable")
}
