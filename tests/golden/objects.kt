fun announce(what: String): Int {
    println("init " + what)
    return 7
}

object Counter {
    var n = 0
    fun inc(): Int {
        n++
        return n
    }
}

object Lazy {
    val seven: Int = announce("Lazy")
    fun value(): Int = seven * 2
}

// reads another object: its initialiser goes through the accessor of Lazy
object Derived {
    val total: Int = Lazy.value() + 1
}

class Point(val x: Int, val y: Int) {
    companion object {
        const val ORIGIN_NAME = "origin"
        var created = 0
        fun origin(): Point {
            created++
            return Point(0, 0)
        }
    }

    fun describe() = "$x,$y"
}

fun main() {
    println("start")
    println(Counter.inc())
    println(Counter.inc())
    println(Counter.n)
    println("before lazy")
    println(Derived.total)
    println(Lazy.value())
    println(Lazy.value())
    println(Point.origin().describe())
    println(Point.created)
    println(Point.ORIGIN_NAME)
}
