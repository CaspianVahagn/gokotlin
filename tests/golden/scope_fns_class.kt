class Vec(var x: Int, var y: Int) {
    fun sum() = x + y
}

fun main() {
    val p = Vec(3, 4)
    val a = with(p) { x + y }
    println(a)
    val b = p.run { x * y }
    println(b)
    val c = p.apply { x = 10 }
    println(c.x)
    println(p.x)
    val d = p.let { it.y + 1 }
    println(d)
    val e = p.also { it.y = 20 }
    println(e.sum())
    p.run { y += 1 }
    println(p.y)
    println(with(Vec(1, 2)) { sum() })
}
