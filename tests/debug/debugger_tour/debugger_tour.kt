// S8-11: the program the debugger tests (and the sandbox-IDE checks) run against: every breakpoint kind has a target here.
// Keep the line numbers: the plugin's DebuggerTourTest refers to them.
open class Shape(val name: String) {
    open fun area(): Int = 0
    open fun describe(): String = name + " " + area()
}

class Square(val side: Int) : Shape("square") {
    override fun area(): Int = side * side
}

class Counter {
    val label: String by lazy { "counter" }
    var total = 0
    fun add(n: Int): Int {
        total = total + n
        return total
    }
}

enum class Color { RED, GREEN }

data class Point(val x: Int, val y: Int)

fun guarded(n: Int): Int {
    try {
        if (n > 2) throw IllegalStateException("too big")
        return n * 2
    } catch (e: IllegalStateException) {
        return -1
    }
}

fun total(xs: List<Int>): Int {
    var sum = 0
    for (x in xs) {
        sum = sum + x
    }
    return sum
}

fun nullable(flag: Boolean): Int? {
    return if (flag) 7 else null
}

fun fail(): Int {
    throw IllegalArgumentException("uncaught")
}

fun main() {
    val shape: Shape = Square(3)
    println(shape.describe())
    val counter = Counter()
    val xs = mutableListOf(1, 2, 3)
    val doubled = xs.map { it * 2 }.filter { it > 2 }
    val color = Color.GREEN
    val point = Point(1, 2)
    val pair = Pair("a", 1)
    val present: Int? = nullable(true)
    val absent: Int? = nullable(false)
    println(counter.label + " " + color + " " + point + " " + pair + " " + present + " " + absent + " " + doubled)
    var i = 0
    while (i < 5) {
        counter.add(i)
        i = i + 1
    }
    println(total(xs) + counter.total)
    println(guarded(1))
    println(guarded(3))
    val r = runCatching { guarded(5) }
    println(r.getOrNull())
    println(fail())
}
