package lib

// P-887: members of companions of another Go package, or of a library, whose arguments are evaluated by the program after the start
fun log(s: String): Int {
    println(s)
    return s.length
}

class Fun {
    companion object {
        init {
            println("lib Fun")
        }

        fun g(n: Int, m: Int = log("default")) = n * 10 + m
    }
}

class Reordered {
    companion object {
        val t = log("lib Reordered")

        fun g(a: Int, b: Int) = a * 10 + b
    }
}

class Prop {
    companion object {
        init {
            println("lib Prop")
        }

        var v = 0
    }
}

open class Base {
    companion object {
        init {
            println("lib Base")
        }
    }
}

class Derived : Base() {
    companion object {
        fun g(n: Int) = n
    }
}

interface Face {
    companion object {
        init {
            println("lib Face")
        }

        fun g(n: Int) = n
    }
}

class Inl {
    companion object {
        init {
            println("lib Inl")
        }

        fun g(n: Int) = n
    }
}

inline fun inl(n: Int): Int = n + Inl.g(log("in the body"))

class Entry {
    companion object {
        init {
            println("lib Entry")
        }

        fun g(e: Color) = e.ordinal
    }
}

enum class Color {
    RED, GREEN;

    companion object {
        init {
            println("lib Color")
        }
    }
}

class Counted {
    companion object {
        init {
            counter++
        }

        fun g(n: Int) = n
    }
}

var counter = 0

class Quiet {
    companion object {
        val xs = listOf(1)

        fun g(n: Int) = xs[0] + n
    }
}

// defaults that the program fills in: an effect, a default that reads the parameter before it, a name that Go does not export
class Filled {
    companion object {
        init {
            println("lib Filled")
        }

        private val base = log("base")

        private fun hidden() = log("hidden default")

        fun g(n: Int, m: Int = log("effect")) = n * 10 + m

        fun two(a: Int, b: Int = log("b") + a, c: Int = b * 2) = "$a $b $c"

        fun own(n: Int, m: Int = base + hidden()) = n + m

        operator fun get(i: Int) = base + i

        operator fun set(i: Int, x: Int) = println("set $i $x")
    }
}

enum class Filling(val n: Int) {
    A(1);

    companion object {
        init {
            println("lib Filling")
        }

        fun g(n: Int, m: Int = log("filling")) = n + m
    }
}

interface Measured {
    fun measure(): Int
}

class Ruler {
    companion object : Measured {
        init {
            println("lib Ruler")
        }

        override fun measure() = 3
    }
}

fun total(s: Measured, n: Int, m: Int = log("total")) = s.measure() + n + m
