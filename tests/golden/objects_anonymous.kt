interface Shape {
    fun area(): Double
}

fun make(k: Double): Shape = object : Shape {
    override fun area() = k * 2
}

fun counter(): Int {
    val base = 10
    val o = object {
        val x = base + 1
        fun twice() = x * 2
    }
    return o.twice()
}

fun nested(p: Int): Int {
    val o = object {
        val inner = object {
            fun value() = p + 1
        }
        fun get() = inner.value()
    }
    return o.get()
}

fun main() {
    val s: Shape = object : Shape {
        override fun area() = 2.0
    }
    println(s.area())
    println(make(3.0).area())
    println(counter())
    println(nested(4))
    val t = object : Shape {
        override fun area() = 2.0
        fun doubled() = area() * 2
    }
    println(t.doubled())
    val o = object {
        val x = 1
    }
    println(o.x)
}
