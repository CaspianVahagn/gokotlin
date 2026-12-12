package sample

// The training project of the start-up cache (P-250): no Go imports here, so this file alone also trains the frontend and the backend when Go packages cannot be bound.

sealed interface Shape {
    val name: String
    fun area(): Double
}

data class Circle(val radius: Double) : Shape {
    override val name: String get() = "circle"
    override fun area(): Double = 3.14159 * radius * radius
}

data class Rect(val width: Double, val height: Double) : Shape {
    override val name: String get() = "rect"
    override fun area(): Double = width * height
}

object Origin : Shape {
    override val name = "origin"
    override fun area() = 0.0
}

enum class Size(val limit: Double) { SMALL(1.0), MEDIUM(10.0), LARGE(Double.MAX_VALUE) }

fun sizeOf(s: Shape): Size = listOf(Size.SMALL, Size.MEDIUM, Size.LARGE).first { s.area() <= it.limit }

fun describe(s: Shape): String = when (s) {
    is Circle -> "a circle of radius ${s.radius}"
    is Rect -> if (s.width == s.height) "a square of side ${s.width}" else "a ${s.width} x ${s.height} rectangle"
    Origin -> "the origin"
}

class Inventory<T : Shape> {
    private val items = ArrayList<T>()
    val all: List<T> get() = items
    fun add(item: T): Inventory<T> { items.add(item); return this }
    fun largest(): T? = items.maxByOrNull { it.area() }
    fun bySize(): Map<Size, List<T>> = items.groupBy(::sizeOf)
}

fun <T : Shape> Inventory<T>.total(): Double = all.map { it.area() }.sum()

class ShapeException(message: String) : Exception(message)

fun parse(spec: String): Shape {
    val parts = spec.split(":")
    return when (parts[0]) {
        "c" -> Circle(parts.getOrNull(1)?.toDoubleOrNull() ?: throw ShapeException("bad radius in '$spec'"))
        "r" -> Rect(parts[1].toDouble(), parts[2].toDouble())
        "o" -> Origin
        else -> throw ShapeException("unknown shape '$spec'")
    }
}

fun report(specs: List<String>): String {
    val inv = Inventory<Shape>()
    val errors = StringBuilder()
    for (spec in specs) {
        try {
            inv.add(parse(spec))
        } catch (e: ShapeException) {
            errors.append(e.message ?: "?").append('\n')
        } finally {
            errors.append("")
        }
    }
    val lines = inv.bySize().entries.sortedBy { it.key.ordinal }.map { (size, shapes) -> "$size: " + shapes.joinToString { describe(it) } }
    val counts = inv.all.map { it.name }.distinct().associateWith { n -> inv.all.count { it.name == n } }
    var i = 0
    while (i < 3 && i < lines.size) i++
    return lines.joinToString("\n") + "\nlargest: ${inv.largest()?.let(::describe) ?: "none"}\ntotal: ${inv.total()}\ncounts: $counts\n" + errors.toString()
}
