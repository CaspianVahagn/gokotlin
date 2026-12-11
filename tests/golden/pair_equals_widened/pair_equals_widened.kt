// A Pair / Triple equals another one with equal components whatever their type arguments, as Kotlin's data class does; equal tuples hash equally (P-195).
// A box (`Int?`, a `*int`) equals the value it holds, so a tuple equals its widened copy, whose component is the value (P-192).
fun anyOf(p: Pair<Int?, String>): Pair<Any?, Any> = p
fun tripleOf(t: Triple<Int?, Long, String?>): Triple<Any?, Any, Any?> = t

fun main() {
    val p = Pair<Int?, String>(5, "five")
    val q: Any = anyOf(p)
    println(p == q)
    println(p.hashCode() == q.hashCode())
    println("${q == p} ${p.equals(q)} ${p != q}")
    println(p.hashCode())
    println(Pair<Int, String>(1, "a") == Pair<Any, Any>(1, "a"))
    println(Pair<Int, String>(1, "a") == Pair<Any, Any>(1L, "a"))
    val n = Pair<Int?, String>(null, "x")
    println("${n == anyOf(n)} ${n == Pair<Any?, Any>(0, "x")}")
    val t = Triple<Int?, Long, String?>(1, 2L, null)
    val u = tripleOf(t)
    println("${t == u} ${t.hashCode() == u.hashCode()} ${t.equals(Triple(1, 2L, "c"))}")
    val tr: Any = Triple(1, 2, 3)
    println(Pair(1, 2) == tr)
    // the same rule outside a tuple: an `Int?` equals an `Any` that holds the same Int
    val a: Int? = 5
    val b: Any = 5
    val c: Any? = null
    val d: Int? = null
    println("${a == b} ${b == a} ${a != b} ${c == d} ${a == c}")
}
