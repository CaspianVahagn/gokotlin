// P-410 (Q705): the receiver of a class's methods avoids the parameter names of those methods, so the parameters keep their Kotlin names:
// the first letter, else the initials (two letters or more), else the first letter with `_`.

// `t` is a parameter: the initials `tn`
class TreeNode(val value: Int) {
    fun plus(t: Int): Int = value + t
}

// one capital letter: the receiver is `p_`, the parameter stays `p`
data class Point(val x: Int, val y: Int) {
    operator fun plus(p: Point): Point = Point(x + p.x, y + p.y)
}

// no method parameter is `b`: the receiver stays `b`; a constructor parameter does not count, it is renamed only where the constructor names the value (`b_`)
class Box(b: Int) {
    val side = b * 2
    fun grow(by: Int): Int = side + by
}

// a local (not a parameter) named like the receiver is still renamed
class Cell(val v: Int) {
    fun twice(): Int {
        val c = v * 2
        return c
    }
}

// an interface with a default method: its implementers' forwarders keep the parameter names too
interface Shape {
    fun area(): Int
    fun scaled(s: Int): Int = area() * s
}

class Square(val side: Int) : Shape {
    override fun area(): Int = side * side
}

// enum entry bodies share the enum's receiver
enum class Op {
    ADD { override fun apply(o: Int, p: Int): Int = o + p },
    MUL { override fun apply(o: Int, p: Int): Int = o * p };

    abstract fun apply(o: Int, p: Int): Int
}

fun main() {
    println(TreeNode(3).plus(4))
    println(Point(1, 2) + Point(3, 4))
    println(Box(2).grow(1))
    println(Cell(5).twice())
    println(Square(3).scaled(2))
    println(Op.ADD.apply(2, 3) + Op.MUL.apply(2, 3))
}
