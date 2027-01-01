package lib

// P-884: constructors of another Go package, or of a library, whose arguments are evaluated by the program after the start; also of a final class with a private companion
fun log(s: String): Int {
    println(s)
    return s.length
}

class Fin(val n: Int) {
    private companion object {
        val t = log("lib Fin")
    }

    fun tag() = t
}

open class Own(val n: Int, val m: Int = log("default")) {
    companion object {
        init {
            println("lib Own")
        }
    }
}

// starts nothing itself
open class Middle(val k: Int) : Far(k)

open class Far(val n: Int) {
    private companion object {
        val t = log("lib Far")
    }

    fun tag() = t
}

open class Other(val n: Int, val m: Int = log("other default")) {
    companion object {
        init {
            println("lib Other")
        }
    }
}

class Gen<T>(val v: T) {
    companion object {
        val n = log("lib Gen")
    }
}

class Inl(val n: Int) {
    private companion object {
        val t = log("lib Inl")
    }

    fun tag() = t
}

inline fun inl(n: Int): Inl = Inl(n + log("in the body"))

class Late(val n: Int) {
    companion object {
        val t = log("lib Late")
    }
}

class Counted(val n: Int) {
    companion object {
        init {
            counter++
        }
    }
}

var counter = 0

class Quiet(val n: Int) {
    private companion object {
        val xs = listOf(1)
    }

    fun first() = xs[0]
}
