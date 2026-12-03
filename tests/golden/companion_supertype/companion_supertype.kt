interface Shape {
    fun area(): Int
    fun describe(): String = "shape of " + area()
}

interface Labeled {
    val label: String
}

class P {
    companion object : Shape {
        override fun area() = 1
    }
}

class Q(val side: Int) {
    companion object : Shape, Labeled {
        var scale = 2
        override val label = "q"
        override fun area() = scale * 10
        override fun describe(): String = "Q:" + area()
        fun make() = Q(scale)
    }
}

fun show(s: Shape): String = s.describe() + "/" + s.area()

fun main() {
    println(show(P))
    println(P.area())
    println(P.describe())
    val s: Shape = Q
    println(s.area())
    println(show(Q))
    Q.scale = 3
    println(show(Q))
    println(Q.make().side)
    val l: Labeled = Q
    println(l.label)
    val any: Any = P
    println(any is Shape)
    println(Q.Companion.area())
}
