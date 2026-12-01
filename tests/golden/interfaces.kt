interface Shape {
    val name: String
    fun area(): Double
    fun describe() = name + " area=" + area()
    fun twice(f: Int): Int = f * 2
}

interface Scalable : Shape {
    fun scale(k: Double): Double = area() * k
}

interface Greeter {
    fun hello(): String = "hello"
}

interface Polite {
    fun bow(): String = "bow"
}

class Circle(val r: Double) : Shape {
    override val name: String = "circle"
    override fun area() = 3.0 * r * r
}

class Square(val side: Double) : Scalable {
    override val name: String
        get() = "square"
    override fun area() = side * side
    override fun describe() = "SQUARE " + area()
}

class Butler : Greeter, Polite {
    override fun hello() = "good day"
}

class Holder(var item: Shape?, val all: List<Shape>) {
    fun nameOrNone(): String = if (item == null) "none" else "some"
}

fun show(s: Shape) {
    println(s.describe())
    println(s.twice(21))
}

fun pick(c: Circle?): Shape? = c

fun main() {
    val shapes: List<Shape> = listOf(Circle(1.0), Square(2.0))
    for (s in shapes) show(s)
    val sq = Square(3.0)
    println(sq.scale(2.0))
    println(sq.name)
    val b = Butler()
    println(b.hello())
    println(b.bow())
    val g: Greeter = b
    println(g.hello())
    val h = Holder(null, shapes)
    println(h.nameOrNone())
    h.item = sq
    println(h.nameOrNone())
    println(h.all.size)
    val none: Circle? = null
    println(pick(none) == null)
    println(pick(Circle(2.0)) == null)
    var cur: Shape? = null
    cur = Circle(1.0)
    println(cur == null)
}
