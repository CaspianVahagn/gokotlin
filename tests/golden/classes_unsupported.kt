class Outer(val n: Int) {
    class Nested(val m: Int)
}

class Plain(val v: Int)

data class Pt(val x: Int)

fun main() {
    val p = Plain(1)
    println(p.toString())
    println(p.hashCode())
}
