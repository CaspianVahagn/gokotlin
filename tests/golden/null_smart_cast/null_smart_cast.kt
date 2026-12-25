// P-496: a value that a test found null is `Nothing?`
fun use(s: String?): String = s ?: "nil"
fun f(x: String?): String { if (x == null) { val y = x; println(y); println(use(x)); println(x == null); return use(y) }; return x }
fun g(x: Int?): Int? { if (x == null) return x; return x + 1 }
fun h(x: List<Int>?): List<Int>? = if (x == null) x else x + 1
fun k(x: Any?): String = when (x) { null -> "n$x"; else -> "v$x" }
fun <T> t(x: T?): T? = if (x == null) x else x
class C(val p: String?) { fun r(): String? { if (p == null) return p; return p + "!" } }
fun w(x: Int?): String { val q = if (x == null) x else null; println(q); return "$q" }
fun main() { println(f(null)); println(f("a")); println(g(null)); println(g(1)); println(h(null)); println(h(listOf(1))); println(k(null)); println(k(3)); println(t<String>(null)); println(t(4)); println(C(null).r()); println(C("c").r()); println(w(null)); println(w(1)) }
