package app

import lib.*

class Mine(v: Var<Int>) : Var<Int> by v
class Twice : IntVar() { override fun all(vararg xs: Int): Int = super.all(*xs) * 2; override fun opt(x: Int?, vararg xs: String): Int? = null }
fun load(): Int? = 3
fun isNul(x: String?): Boolean = x == null

fun main() {
    each(ints(2)) { println(it) }; println(Src<String> { null }.next()); println(Src(::load).next()); println(first { 9 }); println(first(IntSrc(::load)))
    val p = Pred<String> { it == "a" }; println(p.not(null)); println(p.ok("a")); println(Pred(::isNul).ok(null))
    val h = Hooks<() -> Int>(); println(h.take() == null); h.hook = { 4 }; println(h.take()?.invoke())
    val m = Mine(IntVar()); println(m.all(1, 2)); println(m.opt(1, "a")); println(m.opt(null)); println(Twice().all(3)); println((Twice() as Var<Int>).opt(3))
}
