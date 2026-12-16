// P-337 (MK-32): `opts.forEach { }` over a `vararg` of a class of the program ranges over the parameter itself, also inside `apply { }`, as `for (o in opts)` does.

class Config {
    var width = 0
    val names = ArrayList<String>()
}

fun interface Option {
    fun apply(c: Config)
}

open class Shape(val name: String)

class Circle(name: String) : Shape(name)

fun withWidth(w: Int) = Option { it.width = w }

fun withName(n: String) = Option { it.names.add(n) }

fun configure(vararg opts: Option): Config = Config().apply { opts.forEach { it.apply(this) } }

fun configureLoop(vararg opts: Option): Config {
    val c = Config()
    for (o in opts) o.apply(c)
    return c
}

fun names(vararg shapes: Shape): String {
    val sb = StringBuilder()
    shapes.forEachIndexed { i, s -> sb.append(i).append(s.name) }
    return sb.toString()
}

// an array of a subtype viewed as `Array<out Shape>`: the same Go slice it was made as
fun circles(): String {
    val cs: Array<out Shape> = arrayOf(Circle("c1"), Circle("c2"))
    var all = ""
    cs.forEach { all += it.name }
    return all
}

fun main() {
    val c = configure(withWidth(3), withName("a"), withName("b"))
    println(c.width)
    println(c.names)
    println(configureLoop(withWidth(5)).width)
    println(configure().width)
    println(names(Shape("s"), Circle("c")))
    println(circles())
}
