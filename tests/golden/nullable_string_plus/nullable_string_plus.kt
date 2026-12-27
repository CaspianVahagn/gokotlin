class Pt(val x: Int)
fun s(b: Boolean): String? = if (b) "s" else null
fun literals() {
    val n = s(false); val y = s(true); println(n + "!"); println(y + 1); println(n + n); println("a" + n); println(n.plus(2)); println(n?.plus("x")); var v: String? = null; v += "z"; println(v); v = null; v += null; println(v)
    try { error("m") } catch (e: Exception) { println(e.message + "?" + 3 + 'c') }; println(n.orEmpty() + n.toString() + n.isNullOrEmpty()); val f = y + Pt(1).x; println(f); println("".plus(null)); println((n + "").length)
}
class P(var name: String, val nick: String?)
fun tell(x: String): String? { println("tell $x"); return if (x == "n") null else x }
class C { var s: String? = "c"; var log = StringBuilder(); fun bump(): Int { s = "d"; return 1 } }
var glob: String? = "g"
fun poke(): String { glob = null; return "!" }
inline fun twice(f: () -> String) = f() + f()
fun <T : String?> gen(t: T) = t + "g"
fun main() {
    literals()
    println(tell("a") + tell("n") + tell("b"))
    val c = C(); println(c.s + c.bump() + c.s)
    println(glob + poke() + glob)
    var t: String? = tell("n"); t += 1; println(t); t += null; println(t)
    var u = "x"; u += tell("n"); println(u)
    val xs = listOf("a", null); for (x in xs) println(x + "-" + x)
    val m = mapOf("a" to "b"); println(m["a"] + m["z"])
    val a = arrayOfNulls<String>(2); a[0] += "0"; println(a[0] + a[1])
    val l = mutableListOf<String?>(null); l[0] += "l"; println(l)
    val p = P("n", null); println(p.nick + p.name); println(twice { p.nick + "." })
    println(gen<String?>(null) + gen("h"))
    val f: (Any?) -> String = tell("n")::plus; println(f(2))
    println(listOf(p).map(P::name)); println(P::name.get(p) + P::nick.get(p)); val r = P::name; println(r.get(p) + r(p) + r.invoke(p)); println(p::name.get() + p::nick.get())
    println(null + "z"); println(listOf("q", null).fold("") { acc, s -> acc + s })
    val g: String? = null; val h = g + g; println(h.length)
}
