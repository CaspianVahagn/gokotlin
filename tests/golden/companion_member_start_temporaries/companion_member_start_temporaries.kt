// P-887: the other places where the receiver of a call, or an argument, is kept in a variable: a safe call, `E[i] += x`, `E[i]++`, `val (a, b) = E`, the scope functions, a companion given as a value
// of its interface. None of them keeps a companion, which has no type of its own in Go.
fun log(s: String): Int {
    println("arg $s")
    return s.length
}

class Safe {
    companion object {
        init {
            println("START Safe")
        }

        var v = 1

        fun g(n: Int, m: Int = log("default")) = n * 10 + m

        fun text(n: Int): String? = if (n > 1) "text" else null
    }
}

class Cells {
    companion object {
        init {
            println("START Cells")
        }

        private val cells = intArrayOf(1, 2, 3, 4)

        operator fun get(i: Int) = cells[i]

        operator fun set(i: Int, x: Int) {
            println("set $i $x")
            cells[i] = x
        }
    }
}

class Steps {
    companion object {
        init {
            println("START Steps")
        }

        private var n = 0

        operator fun get(i: Int) = n + i

        operator fun set(i: Int, x: Int) {
            n = x
        }
    }
}

class Parts {
    companion object {
        init {
            println("START Parts")
        }

        operator fun component1() = log("one")

        operator fun component2() = "two"
    }
}

class Scope {
    companion object {
        init {
            println("START Scope")
        }

        var v = 1

        fun g(n: Int, m: Int = log("default")) = n * 10 + m + v

        fun inside() = this?.run { let { g(log("inside").let { it + 1 }) } }
    }
}

interface Shape {
    fun area(): Int
}

class Square {
    companion object : Shape {
        init {
            println("START Square")
        }

        override fun area() = 4
    }
}

class Circle {
    companion object : Shape {
        init {
            println("START Circle")
        }

        override fun area() = 3
    }
}

class Line {
    companion object : Shape {
        init {
            println("START Line")
        }

        override fun area() = 1
    }
}

class Dot {
    companion object : Shape {
        init {
            println("START Dot")
        }

        override fun area() = 0
    }
}

fun total(s: Shape, n: Int, m: Int = log("default of total")) = s.area() + n + m

fun after(n: Int, s: Shape, m: Int = log("default of after")) = s.area() + n + m

inline fun twice(s: Shape, f: (Int) -> Int): Int = f(s.area()) + f(s.area())

class Holder(val shape: Shape, val n: Int, val m: Int = log("default of Holder")) {
    companion object {
        init {
            println("START Holder")
        }
    }
}

fun yes() = true

fun main() {
    println(Safe?.g(log("safe")))
    println(Safe?.text(log("safe"))?.length ?: 0)
    println(Safe?.text(1)?.length ?: 0)
    Safe?.v = log("write")
    println(Safe?.v)
    Cells[log("i")] += 2
    Cells[log("i")]++
    println(Cells[log("i")]--)
    println(++Cells[0])
    Steps[log("step")]++
    println(Steps[1])
    val (a, b) = Parts
    println("$a $b")
    println(Scope.run { g(log("run").let { log("let") + it }) })
    println(with(Scope) { v = log("with").let { it + 1 }; g(1) })
    println(Scope.apply { v += log("apply").let { it + 1 } }.v)
    println(Scope.inside())
    println(total(Square, if (yes()) log("square") else 1))
    println(after(log("circle").let { it + 1 }, Circle))
    println(Holder(Dot, log("dot").let { it + 1 }).n)
    println(twice(Square) { it + log("twice") })
    val shapes = mutableMapOf<String, Shape>()
    println(shapes.put("a", Line) == null)
    println(shapes.put("a", if (yes()) Square else Line)?.area())
    val list = mutableListOf<Shape>(Square)
    println(list.set(log("i") - 1, Line).area())
}
