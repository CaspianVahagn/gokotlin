// P-830: a name that an inner block declares again is another variable: the outer one is still unread, also as the variable of a loop or a type switch
sealed class R
class A(val n: Int) : R()
class B(val s: String) : R()
fun f(r: R) = when (r) { is A -> { r.n.let { 5 }; val r = 7; println(r); 1 } is B -> { val r = "b"; println(r); 2 } }
fun main() {
    for (x in listOf(1, 2)) { if (run { false }) println(x); val x = 5; println(x) }
    for ((k, v) in mapOf(1 to 2)) { v.let { 3 }; val v = "v"; println("$k$v") }
    for ((i, x) in listOf("a").withIndex()) { x.let { 3 }; val x = i; println(x) }
    println(f(A(1)) + f(B("x")))
    var y = 1
    if (true) { val y = 2; println(y) }
    y = 3
    listOf(1).forEach { e -> e.let { 1 }; run { val e = 2; println(e) } }
    val m = mapOf(1 to 2)
    m[1]?.let { q -> q.let { 5 }; val q = 6; println(q) }
    try { error("x") } catch (e: Exception) { e.let { 1 }; val e = 4; println(e) }
}
