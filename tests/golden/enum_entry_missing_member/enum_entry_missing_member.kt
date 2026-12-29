// P-819: an enum entry that does not implement an abstract member, with a body of its own and without one
interface Priced {
    fun price(): Int
}

enum class Complete(val base: Int) : Priced {
    A(1),
    B(2) {
        override fun price() = base * 2
    };

    override fun price() = base
}

enum class Op {
    ADD {
        override fun apply(a: Int, b: Int) = a + b
    },
    SUB { },
    MUL;

    abstract fun apply(a: Int, b: Int): Int
}

enum class Fruit : Priced {
    APPLE,
    PEAR {
        override fun price() = 3
    }
}

fun main() = println(Complete.B.price())
