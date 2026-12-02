enum class Op(val sym: String) {
    ADD("+") {
        override fun apply(a: Int, b: Int) = a + b
    },
    SUB("-") {
        override fun apply(a: Int, b: Int) = a - b
        override fun label() = "minus " + helper()
        private fun helper() = name.lowercase() + sym
    },
    MUL("*") {
        override fun apply(a: Int, b: Int): Int {
            var r = 0
            for (i in 0 until b) r += a
            return r
        }
    };

    abstract fun apply(a: Int, b: Int): Int
    open fun label(): String = "op " + sym
}

enum class Planet(val mass: Int) {
    SMALL(1) {
        override val title = "small one"
    },
    BIG(100) {
        override val title: String get() = "big " + mass
    },
    PLAIN(5);

    open val title: String = "plain"
}

interface Greeter {
    fun greet(): String
}

enum class Mood : Greeter {
    HAPPY {
        override fun greet() = "yay"
    },
    SAD {
        override fun greet() = "oh"
    }
}

enum class Stat {
    MAX {
        override fun apply(xs: List<Int>): String {
            var m = Int.MIN_VALUE
            xs.forEach { if (it > m) m = it }
            return "max $m"
        }
    },
    EVENS {
        override fun apply(xs: List<Int>): String {
            val r = xs.map { it * 3 }.filter { it % 2 == 0 }
            return "evens " + r.joinToString(",") + " " + xs.size.let { it + 1 }
        }
    },
    KIND {
        override fun apply(xs: List<Int>): String = when {
            xs.isEmpty() -> "empty"
            xs.size > 2 -> "many ${xs.size}"
            else -> "few"
        }
    };

    abstract fun apply(xs: List<Int>): String
}

fun describe(op: Op): String = when (op) {
    Op.ADD -> "adds"
    Op.SUB -> "subtracts"
    Op.MUL -> "multiplies"
}

fun main() {
    println(Op.ADD.apply(2, 3))
    println(Op.SUB.apply(2, 3))
    println(Op.MUL.apply(4, 5))
    for (op in Op.values()) println(op.name + " " + op.sym + " " + op.label() + " " + describe(op))
    var total = 0
    for (op in Op.entries) total += op.apply(10, 2)
    println(total)
    for (p in Planet.entries) println(p.name + ": " + p.title + " " + p.mass)
    val g: Greeter = Mood.SAD
    println(g.greet())
    println(Mood.valueOf("HAPPY").greet())
    for (st in Stat.entries) println(st.apply(listOf(1, 2, 3)))
    println(Stat.KIND.apply(listOf()))
}
