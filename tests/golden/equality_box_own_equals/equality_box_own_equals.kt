// P-475: a value class with an equals of its own compares its box (`Loose?` in a list or a type parameter) as its value, in both directions.
value class Loose(val a: Int, val note: String) { override fun equals(other: Any?) = other is Loose && other.a == a; override fun hashCode() = a }
value class Loose2(val a: Int, val n: String) { override fun equals(other: Any?): Boolean { val g = { other is Loose2 }; if (!g()) return false; return (other as Loose2).a == a }; override fun hashCode() = a }
value class Seg(val a: Int, val b: Double)
fun <A, B> eq(a: A, b: B) = a == b
fun <T> n(t: T): T? = t
fun main() {
    val x: Loose? = Loose(1, "a")
    val y = Loose(1, "b")
    val z: Loose? = null
    println(eq(x, y))
    println(eq(y, x))
    println(eq(x, x))
    println(eq(z, y))
    println(eq(y, z))
    val xs: List<Loose?> = listOf(x, null)
    val ys: List<Loose?> = listOf(y, null)
    println(xs == ys)
    println(xs.contains(y))
    println(xs.indexOf(null))
    println(xs.hashCode() == ys.hashCode())
    val p: Loose2? = Loose2(1, "a")
    val q = Loose2(1, "b")
    println(eq(p, q))
    println(eq(q, p))
    println(eq(p, Loose2(2, "a")))
    val s: Seg? = Seg(1, Double.NaN)
    println(eq(s, Seg(1, Double.NaN)))
    println(eq(Seg(1, 0.0), s))
    println(eq(s, s))
    println(mapOf("k" to s) == mapOf("k" to s))
    println(listOf(listOf(s)) == listOf(listOf(s)))
    println(eq(x, 1))
    println(eq(1, x))
}
