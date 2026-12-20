// P-414 (Q196): an enum entry body is lowered like any class body: an inlined stdlib call in a property initializer, an anonymous object in an entry
// function and in an `init` block, a `when` with a subject, `in` of a range, a destructuring declaration, a data class. The same inlined loop in a
// property initializer of a companion object (also a package variable).

data class P(val x: Int, val y: Int)

enum class E {
    A {
        val extra = listOf(1, 2).sum()
        override fun g(): Int = object {
            val z = 40
        }.z + extra
    },
    B {
        val kind = when (ordinal) {
            0 -> "first"
            1 -> "second"
            else -> "other"
        }
        val words = listOf("a", "b").joinToString("+") { it.uppercase() }
        val label: String
        init {
            val (a, b) = P(3, 4)
            val o = object {
                fun sum() = a + b
            }
            val inRange = ordinal in 1..3
            label = "$kind $inRange ${o.sum()} $words"
        }
        override fun g(): Int = listOf(P(1, 2), P(3, 4)).sumOf { (x, y) -> x * y }
        override fun text(): String = label
    },
    C {
        override fun g(): Int = 7
    };

    abstract fun g(): Int
    open fun text(): String = name.lowercase()
}

class Box {
    companion object {
        val seed = listOf(5, 6).sum()
    }
}

fun main() {
    println(Box.seed)
    for (e in E.entries) println("${e.name} ${e.g()} ${e.text()}")
}
