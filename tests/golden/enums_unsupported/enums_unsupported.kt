enum class Op {
    ADD {
        override fun apply(a: Int, b: Int) = a + b
    },
    SUB {
        override fun apply(a: Int, b: Int) = a - b
    };

    abstract fun apply(a: Int, b: Int): Int
}

enum class Loud(val text: String) {
    ONE("one");

    init {
        println("created " + text)
    }
}

fun main() {
    println(Op.ADD.apply(1, 2))
    println(Loud.ONE.text)
}
