enum class Op {
    ADD {
        val extra by lazy { 1 }
        override fun apply(a: Int, b: Int) = a + b + extra
    },
    SUB {
        lateinit var note: String
        override fun apply(a: Int, b: Int) = a - b
    };

    abstract fun apply(a: Int, b: Int): Int
}

fun main() {
    println(Op.ADD.apply(1, 2))
}
