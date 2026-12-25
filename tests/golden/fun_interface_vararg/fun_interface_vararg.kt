// P-509: a lambda, a function reference or a function value as a `fun interface` whose method has a `vararg`: it takes the array. The object is evaluated once, a spread is copied where a body writes.
fun interface V<T> { fun f(vararg xs: T): Int }
fun interface S { fun join(sep: String, vararg xs: String): String; fun plus(vararg xs: String): String = join("+", *xs); fun none(): String = join("-") }
fun interface W<T> { fun f(first: T?, vararg xs: T): T? }
fun interface M { fun mid(vararg xs: Int, k: Int): Int }
fun interface U { fun run(vararg xs: Int) }
interface Up<T> { fun g(vararg xs: T): List<T> }
fun interface Down : Up<String>
fun interface N { fun n(vararg xs: String): Array<out String>? }
fun interface P { fun p(vararg fn: Int): Int }
class C : V<String> { override fun f(vararg xs: String): Int = xs.size * 100 }
fun cnt(vararg xs: String): Int = xs.size + 1
fun arr(xs: Array<out String>): Int = xs.size + 2
fun wipe(vararg xs: Int): Int { xs[0] = -1; return xs.size }
fun <T> gen(vararg xs: T): Int = xs.size + 3
class K(val k: Int) { fun m(vararg xs: String): Int = k + xs.size }
fun viaV(v: V<String>, vararg xs: String): Int = v.f(*xs) + v.f()
fun make(): (Array<out String>) -> Int { println("made"); return { it.size + 7 } }
fun main() {
    val v = V<String> { it.size }
    println(v.f("a", "b")); println(v.f()); println(viaV(v, "x", "y", "z")); println(viaV(C(), "x"))
    println(viaV({ xs -> xs.size * 2 }, "1", "2", "3"))
    val vi = V<Int> { xs -> var t = 0; for (x in xs) t += x; t }; println(vi.f(1, 2, 3))
    val s = S { sep, xs -> xs.joinToString(sep) }
    println(s.join("/", "a", "b")); println(s.plus("c", "d")); println(s.none() + "|")
    val w = W<Int> { a, xs -> if (xs.isEmpty()) a else xs[0] + (a ?: 100) }
    println(w.f(1)); println(w.f(null)); println(w.f(null, 2, 3)); println(w.f(5, 6))
    val ws = W<String> { a, xs -> if (xs.size > 1) null else a }
    println(ws.f("q")); println(ws.f("q", "r", "s"))
    println(M { xs, k -> xs.size * k }.mid(1, 2, k = 5))
    println(M { xs, k -> xs.size * k }.mid(k = 5))
    U { println(it.toList()) }.run(4, 5)
    println(Down { it.toList() }.g("u", "v"))
    val up: Up<String> = Down { listOf(it[0]) }; println(up.g("u", "v"))
    println(N { it }.n() == null); println(N { it }.n("a")!!.size); println(N { null }.n("a") == null)
    println(P { it[0] }.p(8))
    println(V<String>(::cnt).f("a")); println(V<String>(::arr).f("a")); println(V<String>(K(10)::m).f("a", "b"))
    println(V<String>(::gen).f("a"))
    val fv: (Array<out String>) -> Int = { it.size + 4 }
    println(V(fv).f("a"))
    var fw: (Array<out String>) -> Int = { it.size + 5 }
    val held = V(fw); fw = { 0 }; println(held.f("a"))
    val once = V(make()); println(once.f() + once.f("a"))
    val a = arrayOf("p", "q")
    val n = intArrayOf(1, 2)
    val z = P { it[0] = 77; it.size }
    println(z.p(*n)); println(n[0])
    println(P(::wipe).p(*n)); println(n[0]); println(P { it[1] }.p(*n))
    var keep: Array<out String> = arrayOf()
    val kp = V<String> { keep = it; 0 }; kp.f(*a); a[0] = "new"; println(keep[0])
    println(M { xs, k -> xs[0] = k; k }.mid(*intArrayOf(1), k = 2))
    val ob = object : V<String> { override fun f(vararg xs: String): Int = -xs.size }; println(ob.f(*a))
}
