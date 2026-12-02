class Outer(val n: Int) {
    inner class Nested(val m: Int)
}

class Pt(val x: Int)

fun main() {
    println(Pt(1).x)
}
