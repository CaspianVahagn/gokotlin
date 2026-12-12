// P-247: KDoc becomes the Go doc comment of the declaration it documents

/** Size of a kibibyte. */
const val KIB = 1024

/** The greeting used by [greet]. */
val greeting = "hello"

/**
 * Greets [name].
 *
 * The line is built from [greeting].
 *
 * @param name who to greet
 * @return the greeting line
 */
fun greet(name: String): String = "$greeting, $name"

/** A point on the plane. */
class Point(
    /** The x coordinate. */
    val x: Int,
    val y: Int,
) {
    /** A point on the diagonal. */
    constructor(d: Int) : this(d, d)

    /** The sum of the coordinates. */
    fun sum(): Int = x + y

    /** The coordinates as text. */
    val text: String
        get() = "($x, $y)"
}

/** Shapes have an area. */
interface Shape {
    /** The area. */
    fun area(): Double

    /** The name of the shape. */
    val name: String
}

/** A square of side [side]. */
class Square(val side: Double) : Shape {
    override fun area(): Double = side * side
    override val name: String get() = "square"
}

/** An open base. */
open class Base(
    /** The label. */
    open val label: String,
) {
    /** Describes it. */
    open fun describe(): String = "base $label"
}

class Derived : Base("d") {
    override fun describe(): String = "derived $label"
}

/** Colours of the rainbow. */
enum class Color {
    /** The first one. */
    RED,
    GREEN,
}

/** The registry of everything. */
object Registry {
    /** How many there are. */
    fun count(): Int = 3
}

class Holder {
    companion object {
        /** Makes a holder. */
        fun make(): Holder = Holder()

        /** The default size. */
        const val SIZE = 2
    }
}

/* a block comment is no KDoc */
fun plain(): Int = 1

// a line comment is no KDoc either
fun alsoPlain(): Int = 2

/** Parses [s] or throws. */
@Throws(IllegalArgumentException::class)
fun parse(s: String): Int = s.toIntOrNull() ?: throw IllegalArgumentException("not a number: $s")

fun main() {
    println(KIB)
    println(greet("Go"))
    val p = Point(1, 2)
    println(p.sum())
    println(Point(3).text)
    val s: Shape = Square(2.0)
    println(s.area())
    println(s.name)
    println(Derived().describe())
    println(Color.RED)
    println(Registry.count())
    println(Holder.make() != null)
    println(Holder.SIZE)
    println(plain() + alsoPlain())
    println(parse("42"))
}
