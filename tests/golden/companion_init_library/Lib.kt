package lib

// P-875: companions of another Go package, or of a library, whose initialisers throw start at their first use; the others are variables of their package
interface Shape {
    fun area(): Int
}

class Limits {
    companion object {
        val max: Int = "12x".toInt()
        val names = listOf("a")
    }
}

class Tables {
    companion object {
        val digits = IntArray(4).also { t -> for (i in 0 until 4) t[i] = i * i }
        val later = lazy { digits[3] + 1 }
    }
}

class Unitary {
    companion object : Shape {
        val started = println("init Unitary")
        override fun area() = 3
    }
}

class Stopped {
    companion object : Shape {
        val never: String = stop("lib")
        override fun area() = 4
    }
}

fun stop(why: String): Nothing = throw IllegalStateException(why)

class Shapes {
    val all = mutableListOf(object : Shape { override fun area() = 5 })
}
