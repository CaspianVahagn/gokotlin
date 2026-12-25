// P-496: `addAll` / `removeAll` / `retainAll` of a `MutableSet` say whether the set changed
fun fill(s: MutableSet<Int>, xs: List<Int>): Boolean = s.addAll(xs)
fun plain(s: MutableSet<Int>, xs: List<Int>) { s.addAll(xs); s.removeAll(listOf(9)); s.retainAll(listOf(1, 2, 3)) }
class Reg { val names = mutableSetOf<String>(); fun reg(vararg n: String): Boolean = names.addAll(n); fun unreg(xs: List<String>) = names.removeAll(xs); fun keep(vararg n: String) { names.retainAll(n) } }
var evals = 0
fun set(): MutableSet<Int> { evals++; return mutableSetOf(1, 2) }
fun xs(): List<Int> { evals += 10; return listOf(2, 3) }
fun main() {
    val s = mutableSetOf(1, 2)
    val r = s.addAll(listOf(2, 3))
    println(r); println(s)
    println(s.addAll(listOf(1, 2, 3))); println(s.addAll(emptyList()))
    println(s.removeAll(listOf(3, 9))); println(s.removeAll(listOf(9))); println(s.removeAll(emptyList()))
    println(s.retainAll(listOf(1, 2, 5))); println(s.retainAll(listOf(1))); println(s)
    println(s.retainAll(emptyList())); println(s.isEmpty()); println(s.retainAll(emptyList()))
    println(fill(s, listOf(4, 5))); println(fill(s, listOf(4)))
    plain(s, listOf(1, 2)); println(s)
    if (s.addAll(listOf(7))) println("changed") else println("same")
    if (!s.removeAll(listOf(8))) println("kept")
    val f = { t: MutableSet<Int> -> t.addAll(listOf(70)) }
    println(f(s)); println(f(s))
    println(s.run { addAll(listOf(80)) })
    println(listOf(1, 2).map { s.addAll(listOf(90)) })
    s.apply { addAll(listOf(91)) }.also { it.removeAll(listOf(91)) }
    println(s.size)
    s.let { it.addAll(listOf(92)) }
    println(92 in s)
    val g = Reg()
    println(g.reg("a", "b")); println(g.reg("a")); println(g.reg()); println(g.unreg(listOf("b"))); println(g.unreg(listOf("b")))
    g.keep("z"); println(g.names)
    println(mutableSetOf("a", "b").retainAll(arrayOf("a"))); println(mutableSetOf("a").retainAll(arrayOf("a"))); println(mutableSetOf("a").removeAll(arrayOf("a")))
    println(set().addAll(xs())); println(evals)
    set().removeAll(xs()); println(evals)
    var n = 0
    while (s.removeAll(listOf(n)) || n < 3) n++
    println(n)
    val u: Unit = run { s.addAll(listOf(1)); Unit }
    println(u)
    println(when { s.addAll(listOf(1)) -> "x"; s.addAll(listOf(1000)) -> "y"; else -> "z" })
    println(s.addAll(s.toList()))
    val ms: MutableSet<String>? = null
    println(ms?.addAll(listOf("a")))
    val both = s.addAll(listOf(500)) && s.removeAll(listOf(500))
    println(both)
}
