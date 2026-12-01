open class Base

object Child : Base()

interface Shape {
    fun area(): Int
}

class P {
    companion object : Shape {
        override fun area() = 1
    }
}

fun P.Companion.ext(): Int = 2

class Q {
    companion object {
        init {
            println("q")
        }
    }
}

fun anonymous(): Int {
    val o = object {
        val x = 1
    }
    return o.x
}

fun main() {
    val c = Child
}
