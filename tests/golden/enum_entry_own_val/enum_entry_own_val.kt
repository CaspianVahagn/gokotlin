enum class E {
    A {
        override val sign = 1
        val extra = 10
        var count = 0
        override fun apply(x: Int): Int { count++; return x + sign + extra + count }
    },
    B { override val sign get() = -1; override fun apply(x: Int) = x * sign + this.sign };

    abstract val sign: Int
    abstract fun apply(x: Int): Int
}
fun main() { println(E.A.apply(1)); println(E.A.apply(1)); println(E.B.apply(3)); println(E.A.sign); for (e in E.entries) println(e.sign) }
