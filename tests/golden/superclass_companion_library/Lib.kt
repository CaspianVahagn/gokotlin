package lib

// P-880: the companions of superclasses in another Go package, or in a library, also a private one; the subclasses are in the program
open class Base {
    companion object {
        val n = println("lib Base")
    }
}

// no companion that starts, between Base and the program's classes
abstract class Middle : Base() {
    companion object {
        const val K = 3
    }

    abstract fun name(): String
}

open class Hidden(val s: String) {
    private companion object {
        private val t = show("lib Hidden")
        val unused = object { val x = 1 }.x
    }

    fun tag() = t
}

fun show(s: String): Int {
    println(s)
    return s.length
}

open class Limits {
    companion object {
        val max: Int = "12x".toInt()
    }
}

// both in the library
class Inner : Middle() {
    companion object {
        val list = listOf(1)
    }

    override fun name() = "inner"
}

open class Quiet {
    private companion object {
        val xs = listOf(1)
    }

    fun first() = xs[0]
}
