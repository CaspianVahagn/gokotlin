// P-693: a program whose `toString`, `equals`, `hashCode` and `compareTo` write and throw nothing: no temporary holds a text, whatever the type hides
interface Shape

class Square(val side: Int) : Shape, Comparable<Square> {
    override fun toString() = "Square($side)"
    override fun equals(other: Any?) = other is Square && other.side == side
    override fun hashCode() = side
    override fun compareTo(other: Square) = side.compareTo(other.side)
}

/** Writes its own builder only, also in a function that gets it. */
class Tree(val name: String, val children: List<Tree>) : Shape {
    override fun toString(): String {
        val sb = StringBuilder()
        fun mark() { sb.append('*') }
        mark()
        render(sb, 0)
        return sb.toString()
    }

    private fun render(sb: StringBuilder, depth: Int) {
        sb.append("$depth$name")
        for (c in children) c.render(sb, depth + 1)
    }
}

/** What it throws, it catches. */
class Careful(val text: String?) : Shape {
    override fun toString(): String = try {
        text ?: throw IllegalStateException("none")
    } catch (e: Exception) {
        "careful"
    }
}

/** The function values with this type only read. */
class Titled(val title: () -> String) : Shape {
    override fun toString() = "Titled(${title()})"
}

data class Group(val name: String, val shapes: List<Shape>) : Shape

fun <T> show(t: T, long: Boolean, name: String?): String = "$t ${if (long) "long" else "short"} ${name ?: "none"}"

fun main() {
    val shapes: List<Shape> = listOf(Square(1), Tree("a", listOf(Tree("b", listOf()))), Careful(null), Titled { "t" })
    val any: Any = Group("g", shapes)
    println("$any ${if (shapes.size > 2) "many" else "few"}")
    for ((i, s) in shapes.withIndex()) {
        val name: String? = if (i > 1) "s$i" else null
        println("$s ${if (i > 0) "next" else "first"} ${name ?: continue} $s")
    }
    println(show(any, true, null))
    println("$shapes ${if (Square(1) in shapes) "in" else "out"} ${if (listOf(Square(2), Square(1)).sorted()[0].side == 1) 1 else 2}")
}
