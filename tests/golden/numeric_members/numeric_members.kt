// Q84: isNaN / isInfinite / isFinite are members of Double and Float; coerceIn and friends work for any Comparable.
class Level(val n: Int) : Comparable<Level> {
    override fun compareTo(other: Level): Int = n - other.n
    override fun toString(): String = "L$n"
}

fun main() {
    val zero = 0.0
    val nan = zero / zero
    val inf = 1.0 / zero
    println(nan.isNaN())
    println(inf.isInfinite())
    println(inf.isFinite())
    println(2.5.isFinite())
    val f = 1.5f
    println(f.isNaN())
    println(f.isInfinite())
    println(f.isFinite())

    println("m".coerceIn("c", "h"))
    println("a".coerceAtLeast("c"))
    println("z".coerceAtMost("h"))
    println(Level(9).coerceIn(Level(1), Level(5)))
    println(Level(0).coerceAtLeast(Level(2)))
    println(Level(3).coerceAtMost(Level(2)))
    println(7.coerceIn(1, 5))
    println(2.5.coerceAtLeast(3.0))
}
