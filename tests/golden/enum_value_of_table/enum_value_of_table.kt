// P-470: `valueOf` looks the name up in the enum's name table (`rt.EnumOrdinal`)

enum class Color { RED, GREEN, DARK_BLUE }

enum class Op {
    ADD {
        override fun apply(a: Int, b: Int) = a + b
    },
    SUB {
        override fun apply(a: Int, b: Int) = a - b
    };

    abstract fun apply(a: Int, b: Int): Int
}

enum class Single { ONLY }

enum class Never

class Outer {
    enum class Inner(val n: Int) {
        ONE(1), TWO(2);

        override fun toString(): String = "#$n"
    }
}

fun unknown(f: () -> Unit) {
    try {
        f()
    } catch (e: IllegalArgumentException) {
        println(e.message)
    }
}

fun main() {
    println(Color.valueOf("DARK_BLUE"))
    println(Op.valueOf("SUB").apply(5, 2))
    println(Single.valueOf("ONLY").ordinal)
    println(Outer.Inner.valueOf("TWO"))
    unknown { Color.valueOf("dark_blue") }
    unknown { Op.valueOf("MUL") }
    unknown { Single.valueOf("") }
    unknown { Never.valueOf("X") }
    unknown { Outer.Inner.valueOf("#1") }
    Color.valueOf("PINK")
}
