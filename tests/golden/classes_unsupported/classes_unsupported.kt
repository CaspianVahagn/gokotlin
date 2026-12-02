class Outer(val n: Int) {
    inner class Nested(val m: Int)
}

class Plain(val v: Int)

class Pt(val x: Int)

fun main() {
    val p = Plain(1)
    println(p.toString())
    println(p.hashCode())
}
