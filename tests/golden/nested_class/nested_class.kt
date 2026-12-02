class Outer(val n: Int) {
    class Nested(val m: Int) {
        fun twice(): Int = m * 2
    }

    data class Pair2(val a: Int, val b: String)

    enum class Color { RED, GREEN }

    interface Greeter {
        fun greet(name: String): String
    }

    object Registry {
        fun size(): Int = 3
    }

    class Deep {
        class Deeper(val tag: String)
    }

    fun make(): Nested = Nested(n)
}

class Other {
    class Nested(val s: String) {
        fun shout(): String = s + "!"
    }
}

class Polite : Outer.Greeter {
    override fun greet(name: String): String = "dear $name"
}

fun main() {
    val o = Outer(4)
    println(o.make().twice())
    println(Outer.Nested(5).twice())
    println(Outer.Pair2(1, "x"))
    println(Outer.Color.GREEN)
    println(Outer.Registry.size())
    println(Outer.Deep.Deeper("t").tag)
    println(Other.Nested("hi").shout())
    println(Polite().greet("Bo"))
}
