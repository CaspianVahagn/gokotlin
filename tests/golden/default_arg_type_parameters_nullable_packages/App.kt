package app

import lib.Hid
import lib.Q
import lib.Src
import lib.ext
import lib.fn

class C(val n: Int) { override fun toString() = "C$n" }
enum class E { A, B }
@JvmInline value class V(val s: String)
class Sub(v: Int?) : Src<Int>(v, 7)
class SubG<K>(v: K?, d: K) : Src<K>(v, d)
fun <T> all(q: Q<T>, h: Hid<T>, v: T?): String = "${q.copy(a = v)} ${q.copy(b = null)} ${h.copy(b = v).text()}"

fun main() {
    println(Q(1, 2).copy(a = listOf(9).getOrNull(0))); println(Q("a", null).copy(b = "z")); println(Q(C(1), C(2)).copy(s = "s")); println(Q<Int?>(null, 3).copy(e = true))
    println(Q(E.A, null).copy(a = null)); println(Q(V("v"), V("w")).copy(a = V("x")))
    println(Hid(1, 2).copy(b = 5).text()); println(Hid(null, "b").copy(n = 5).text()); println(Hid(C(1), null).copy(n = 1).text()); println(Hid(V("h"), V("i")).copy(b = null).text())
    println(Src(1, 2).own()); println(Src(null, "d").own()); println(Src(V("a"), V("b")).own(null)); println(Src(E.A, E.B).ext()); println(Sub(4).own()); println(Sub(null).ext()); println(SubG(null, C(3)).own())
    println(fn(1)); println(fn("a", null)); println(fn(C(1))); println(fn<Int?>(null)); println(all(Q(1, 2), Hid(3, 4), 5)); println(all(Q("a", "b"), Hid("c", null), null))
}
