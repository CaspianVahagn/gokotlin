class Outer(val n: Int) {
    class Nested(val m: Int)
}

class Plain(val v: Int)

open class Base(val b: Int)

fun main() {
    val p = Plain(1)
    println(p.toString())
    println(p.hashCode())
}
