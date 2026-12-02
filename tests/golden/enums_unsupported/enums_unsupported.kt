enum class Op {
    ADD {
        val extra = 1
        override fun apply(a: Int, b: Int) = a + b + extra
    },
    SUB {
        init {
            println("sub")
        }

        override fun apply(a: Int, b: Int) = a - b
    };

    abstract fun apply(a: Int, b: Int): Int
}

fun main() {
    println(Op.ADD.apply(1, 2))
}
