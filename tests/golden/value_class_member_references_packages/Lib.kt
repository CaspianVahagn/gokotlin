package geo

value class Vec(val x: Double, val y: Double) {
    infix fun dot(o: Vec) = x * o.x + y * o.y
    fun half(): Vec? = if (x > 1.0) Vec(x / 2, y / 2) else null
    fun label(prefix: String = "v"): String = "$prefix$x"
    val sum: Double get() = x + y
}

value class Id(val raw: Int) {
    fun plus(n: Int): Id = Id(raw + n)
}

fun Vec.scaled(k: Double): Vec = Vec(x * k, y * k)
