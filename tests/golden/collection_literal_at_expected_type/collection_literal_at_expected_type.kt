// P-202: a collection literal whose element types Kotlin infers narrower than the expected type (`mapOf("a" to 1.5)` declared `Map<String, Double?>` is a
// `mapOf<String, Double>`) is made as the literal of the expected type, each element converted: no P-122 diagnostic, no copy
interface Shape {
    fun area(): Int
}

class Sq(val s: Int) : Shape {
    override fun area(): Int = s * s
}

data class Point(val x: Int, val y: Int)

fun describe(v: Any?): String = when (v) {
    null -> "null"
    is Double -> "double $v"
    is Int -> "int $v"
    is String -> "string $v"
    is Shape -> "shape ${v.area()}"
    else -> "other"
}

fun show(m: Map<String, Double?>): String = "${m["x"]} ${m["y"]}"

fun made(): Map<String, Shape> = mapOf("one" to Sq(1), "two" to Sq(2))

var order = ""

fun step(name: String, v: Double): Double {
    order += name
    return v
}

fun main() {
    // the acceptance program
    val m: Map<String, Double?> = mapOf("a" to 1.5)
    println(m["a"])
    println(m["z"])

    // an argument, a result, a nullable expected type, a mutableMapOf seen as a Map, several entries evaluated in order
    println(show(mapOf("x" to 2.5)))
    println(made()["two"]?.area())
    val maybe: Map<String, Double?>? = mapOf("a" to 3.5)
    println(maybe?.get("a"))
    val mm: Map<String, Double?> = mutableMapOf("p" to 4.5)
    println(mm["p"])
    val ordered: Map<String, Double?> = mapOf("b" to step("b", 1.0), "a" to step("a", 2.0), "c" to step("c", 3.0))
    println(order)
    println("${ordered["a"]} ${ordered["b"]} ${ordered["c"]} ${ordered.size}")

    // values into Any / Any?: a box is its value
    val d: Double? = 6.5
    val anyValues: Map<String, Any?> = mapOf("d" to d)
    println(describe(anyValues["d"]))
    println(anyValues["d"] is Double)
    val anyInts: Map<String, Any> = mapOf("i" to 1, "j" to 2)
    println(describe(anyInts["j"]))

    // data class keys (key structs) and hashed keys at a wider value type
    val points: Map<Point, Double?> = mapOf(Point(1, 2) to 7.5)
    println(points[Point(1, 2)])
    println(points[Point(2, 1)])
    val hashed: Map<List<Int>, Double?> = mapOf(listOf(1) to 8.5)
    println(hashed[listOf(1)])
    println(hashed[listOf(2)])

    // lists and sets
    val l: List<Double?> = listOf(1.5, 2.5)
    println(l)
    val shapes: List<Shape> = listOf(Sq(2), Sq(3))
    println(shapes.sumOf { it.area() })
    val n: Int? = 9
    val anyList: List<Any?> = listOf(n)
    println(anyList[0] is Int)
    val shapeSet: Set<Shape> = setOf(Sq(2))
    println(shapeSet.size)
    val mutableShapes: Set<Shape> = mutableSetOf(Sq(4))
    println(mutableShapes.sumOf { it.area() })
}
