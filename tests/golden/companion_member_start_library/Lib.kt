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
