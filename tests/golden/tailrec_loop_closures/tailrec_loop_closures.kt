// P-807: a lambda that a `tailrec` function hands out keeps the parameters of its own round
tailrec fun caps(n: Int, out: MutableList<() -> Int>): Unit { out.add { n }; if (n > 0) caps(n - 1, out) }
tailrec fun cps(n: Int, k: (Int) -> Int): Int = if (n == 0) k(0) else cps(n - 1) { k(it + n) }
tailrec fun capObj(n: Int, out: MutableList<Any>): List<Any> { out += object { override fun toString() = "o$n" }; return if (n == 0) out else capObj(n - 1, out) }
tailrec fun capSeq(n: Int, xs: List<Int>, out: MutableList<Sequence<Int>>): List<Sequence<Int>> { out += xs.asSequence().map { it * n }; return if (n == 0) out else capSeq(n - 1, xs + n, out) }
tailrec fun capLazy(n: Int, out: MutableList<Lazy<Int>>): Int { out += lazy { n }; return if (n == 0) 0 else capLazy(n - 1, out) }
tailrec fun inlineOnly(n: Int, xs: List<Int>): Int = if (xs.any { it == n }) n else inlineOnly(n - 1, xs.map { it - n })
tailrec fun sorted(n: Int, xs: List<Int>): List<Int> = if (n == 0) xs else sorted(n - 1, xs.sortedBy { (it * n) % 7 })
tailrec fun bound(s: String, out: MutableList<() -> Int>): Int { out += s::length; return if (s.isEmpty()) 0 else bound(s.drop(1), out) }
tailrec fun capLocalFun(n: Int, out: MutableList<() -> Int>): Int {
    fun twice() = n * 2
    out += ::twice
    return if (n == 0) twice() else capLocalFun(n - 1, out)
}
tailrec fun outer(n: Int, s: String): String {
    tailrec fun inner(k: Int, t: String): String = if (k == 0) t else inner(k - 1, t + n)
    return if (n == 0) s else outer(n - 1, inner(n, s))
}
sealed interface Ex { data class Num(val v: Int) : Ex; data class Neg(val e: Ex) : Ex; data class Add(val a: Ex, val b: Ex) : Ex }
tailrec fun cap(e: Ex, out: MutableList<() -> String>): Int = when (e) { is Ex.Num -> { out += { "$e" }; e.v } is Ex.Neg -> { out += { "$e" }; cap(e.e, out) } is Ex.Add -> cap(e.a, out) }
tailrec fun fns(f: (Int) -> Int, n: Int): Int = if (n == 0) f(1) else fns(if (n % 2 == 0) ::dbl else { it -> it + n }, n - 1)
fun dbl(x: Int) = x * 2
inline fun <R> twice(f: (Int) -> R): List<R> = listOf(f(1), f(2))

fun main() {
    val fs = ArrayList<() -> Int>(); caps(4, fs); println(fs.map { it() }); println(cps(5) { it * 2 }); println(capObj(3, ArrayList()))
    println(capSeq(3, listOf(1), ArrayList()).map { it.toList() }); val ls = ArrayList<Lazy<Int>>(); capLazy(3, ls); println(ls.map { it.value })
    println(inlineOnly(5, listOf(9, 8))); println(sorted(3, listOf(5, 3, 1, 2))); val bs = ArrayList<() -> Int>(); bound("abc", bs); println(bs.map { it() })
    val gs = ArrayList<() -> Int>(); println(capLocalFun(3, gs)); println(gs.map { it() }); println(outer(3, "")); println(fns({ it }, 3))
    val o = ArrayList<() -> String>(); println(cap(Ex.Neg(Ex.Add(Ex.Neg(Ex.Num(1)), Ex.Num(2))), o)); println(o.map { it() })
    println(twice { x ->
        tailrec fun q(n: Int): Int = if (n == 0) x else q(n - 1)
        q(5_000_000)
    })
}
