// P-514: `(val b, val a) = e` reads properties by name, of any type and in any order; `[a, b] = e` calls componentN
data class Row(val a: Int, val b: String)
class Box(val r: Row) { val pr: Pair<Int, Int> get() { println("get"); return 1 to 2 } }
fun side(s: String): String { println(s); return s }
fun <T> gen(t: T): Pair<T, T> = t to t
fun opt(n: Int): Row? = if (n > 0) Row(n, "o") else null
sealed interface S { data class A(val x: Int, val y: Int) : S; data class B(val z: String) : S }
fun show(s: S) = when (s) { is S.A -> { (val y, val x) = s; "$y$x" }; is S.B -> { (val z) = s; z } }
fun early(p: Pair<Int, Int>?): Int { (val second, val first) = p ?: return -1; return second - first }
suspend fun sus(): Pair<Int, Int> = 3 to 4
fun main() {
    (val second, val first) = side("1") to side("2"); println("$second $first")
    val [a, b] = side("3") to side("4"); println("$a $b")
    (val sameA = first) = side("5") to side("6"); println(sameA)
    (val twice1 = second, val twice2 = second) = side("7") to side("8"); println(twice1 + twice2)
    (val s1 = second) = Box(Row(1, "b")).pr; println(s1)
    (val g2 = second, val g1 = first) = gen("g"); println(g2 + g1)
    opt(1)?.let { (val b, val a) -> println("$b$a") }
    (val b1 = b) = opt(0) ?: Row(0, "none"); println(b1)
    println(show(S.A(1, 2)) + show(S.B("z")))
    println(early(1 to 5)); println(early(null))
    val c = if (a == "3") { 1 to 2 } else { 3 to 4 }
    (val c2 = second, val c1 = first) = c; println("$c2$c1")
    (val d2 = second, val d1 = first) = if (a == "3") 1 to 2 else 3 to 4; println("$d2$d1")
    val [e1, e2] = when (a) { "3" -> 5 to 6; else -> 7 to 8 }; println("$e1$e2")
    (val length) = "abc"; println(length)
    (val size, val firstOne = lastIndex) = listOf(1, 2, 3); println("$size$firstOne")
    (val message) = IllegalStateException("m"); println(message)
    val fn = fun(r: Row): String { (val b, val a) = r; return "$b$a" }
    println(fn(Row(4, "k")))
    (val any: Any = first) = 1 to 2; println(any)
}
