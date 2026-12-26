// P-645 (GG-005, GG-006): `a?.b ?: c` of a number or a text goes through no pointer, `val h = f() ?: continue` through no temporary
value class Hit(val t: Double, val u: Double)
class Box(val hit: Hit?, val name: String)

var order = ""

fun find(x: Double): Hit? {
    order += "find "
    return if (x > 0.0) Hit(x, x * 2) else null
}

fun box(x: Double): Box? = if (x > 0.0) Box(find(x), "n$x") else null

fun fallback(): Double {
    order += "fallback "
    return -1.0
}

fun nearest(x: Double): Double = find(x)?.t ?: Double.POSITIVE_INFINITY
fun name(x: Double): String = box(x)?.name ?: "none"
fun chain(b: Box?): Double = b?.hit?.t ?: fallback()
fun inside(x: Double): Double = 1.0 + (find(x)?.u ?: 0.0)
fun early(x: Double): Double {
    val t = find(x)?.t ?: return -5.0
    return t
}

fun let(x: Double): Double = find(x)?.let { it.t + it.u } ?: fallback()

fun total(xs: List<Double>): Double {
    var sum = 0.0
    for (x in xs) {
        val h = find(x) ?: continue
        sum += h.t
    }
    return sum
}

// an outer `h` is read between the call and the copy: the temporary stays apart
fun shadow(x: Double): Double {
    val h = 100.0
    run {
        val h = find(x) ?: return h
        return h.t
    }
}

fun main() {
    for (x in listOf(1.0, -1.0)) {
        order = ""
        println("${nearest(x)} ${name(x)} ${chain(box(x))} ${inside(x)} ${early(x)} ${let(x)} ${shadow(x)}")
        println(order)
    }
    println(total(listOf(1.0, -2.0, 3.0)))
}
