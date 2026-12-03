// Q88 (P-17): a List<Circle> used as a List<Shape> is a copy into the target slice type, emitted where the frontend widens.
interface Shape {
    fun area(): Int
}

class Circle(val r: Int) : Shape {
    override fun area(): Int = r * 3
}

class Sq(val s: Int) : Shape {
    override fun area(): Int = s * s
}

class Holder(val shapes: List<Shape>)

fun total(xs: List<Shape>): Int {
    var t = 0
    for (x in xs) t += x.area()
    return t
}

fun List<Shape>.biggest(): Int {
    var best = 0
    for (x in this) if (x.area() > best) best = x.area()
    return best
}

fun circles(): List<Circle> = listOf(Circle(1), Circle(2))

fun asShapes(cs: List<Circle>): List<Shape> = cs

fun describe(xs: List<Any>): String = xs.joinToString(",")

fun firstOrNone(xs: List<Shape>?): String = if (xs == null) "none" else "n=" + xs.size

fun main() {
    val cs: List<Circle> = circles()
    println(total(cs))
    val shapes: List<Shape> = cs
    println(shapes.size)
    println(asShapes(cs)[1].area())
    println(total(listOf(Circle(3), Sq(2))))
    val mixed = listOf(Circle(1), Sq(2))
    println(total(mixed))
    val m: MutableList<Circle> = mutableListOf(Circle(1))
    println(total(m))
    // the copy is a snapshot: the source MutableList changes later, the copy does not
    val snap: List<Shape> = m
    m.add(Circle(5))
    println(snap.size)
    println(m.size)
    println(cs.biggest())
    println(describe(listOf(1, 2, 3)))
    val h = Holder(cs)
    println(h.shapes.size)
    val some: List<Circle>? = cs
    println(firstOrNone(some))
    val nothing: List<Circle>? = null
    println(firstOrNone(nothing))
}
