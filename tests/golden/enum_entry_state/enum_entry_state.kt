enum class Op(val sym: String) {
    ADD("+") {
        val extra = 1
        override fun apply(a: Int, b: Int) = a + b + extra
    },
    SUB("-") {
        var calls = 0
        init {
            println("sub ready " + name)
        }

        override fun apply(a: Int, b: Int): Int {
            calls++
            return a - b - calls
        }

        fun used() = calls
        override fun label() = "minus x" + used()
    },
    MUL("*") {
        val table = listOf(1, 2, 3)
        val total: Int
        init {
            var t = 0
            for (x in table) t += x
            total = t
        }

        override fun apply(a: Int, b: Int) = a * b * total
    };

    abstract fun apply(a: Int, b: Int): Int
    open fun label(): String = "op " + sym
}

enum class Level {
    LOW {
        override var bonus = 10
    },
    HIGH {
        override var bonus = 100
        init {
            bonus += 5
        }
    },
    NONE;

    open var bonus: Int = 0
}

fun main() {
    println(Op.ADD.apply(1, 2))
    println(Op.SUB.apply(10, 3))
    println(Op.SUB.apply(10, 3))
    println(Op.MUL.apply(2, 3))
    println(Op.ADD.label())
    println(Op.SUB.label())
    println(Level.LOW.bonus)
    println(Level.HIGH.bonus)
    println(Level.NONE.bonus)
    Level.LOW.bonus = 11
    Level.NONE.bonus = 7
    Level.HIGH.bonus += 1
    println(Level.LOW.bonus)
    println(Level.NONE.bonus)
    println(Level.HIGH.bonus)
}
