class B<S> {
    val fns = mutableListOf<(S, Any) -> Pair<S, Int>?>()
    inline fun <reified T> on(noinline f: (S, T) -> Pair<S, Int>) { fns.add { s, m -> if (m is T) f(s, m) else null } }
    inline fun apply(s: S, f: (S) -> S): S = f(s)
}

data class Tally(val a: Int)
class PingA

fun main() {
    val b = B<Tally>()
    b.on<PingA> { s, _ -> s.copy(a = s.a + 1) to 1 }
    for (f in b.fns) {
        val r = f(Tally(1), PingA())
        println(r)
        println(f(Tally(1), "other"))
    }
    println(b.apply(Tally(5)) { it.copy(a = it.a * 2) })
}
