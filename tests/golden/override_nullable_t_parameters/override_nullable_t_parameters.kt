// P-487: the uses of a `T?` parameter in an override: null tests, smart casts, `!!`, `when`, comparisons, lambdas, arguments of other functions, conversions.
interface Sink<T> { fun a(x: T?): String; fun b(x: T?, y: T?): Boolean; fun c(x: T?): T?; fun d(x: T?, type: T?): Int }
typealias MI = Int?
fun <T> gen(x: T?, d: T): T = x ?: d
fun <T> ident(x: T?): T? = x
fun plain(x: Int?): Int = x ?: 100
fun anyOf(x: Any?): String = if (x == null) "NULL" else if (x is Int) "int$x" else "other"
class I(var f: Int?) : Sink<Int> {
    var fs: List<Int?> = listOf()
    override fun a(x: Int?): String { val g = { y: Int -> (x ?: 0) + y }; f = x; fs = listOf(x, null, f); val s = x?.let { it * 2 }; val p = Pair(x, 1); var acc = 0; for (i in 0 until (x ?: 2)) acc += i; return "${g(1)} $f $fs $s ${p.first} $acc ${plain(x)} ${anyOf(x)} ${gen(x, 9)} ${ident(x)} ${x.toString()} ${x.hashCode()} ${x as Int?} ${x is Int} ${x?.toLong()} ${x?.takeIf { it > 2 }}" }
    override fun b(x: Int?, y: Int?): Boolean = x == y && (x == null || y != null && x >= y) && f != x
    override fun c(x: MI): Int? { val y = x ?: return null; if (x > 5) return x; if (y == 5) throw IllegalArgumentException("five"); val z: Any? = x; return if (z is Int) z + 1 else x!! }
    override fun d(x: Int?, type: Int?): Int { var r = 0; if (x != null) { r += x; run { r += x * 2 } }; listOf(1, 2).forEach { r += it * (type ?: 1) }; when { x == null && type == null -> return -1; x == 3 -> r += 1000 }; try { r += x!! } catch (e: NullPointerException) { r -= 7 }; return r }
}
class S(val pre: String) : Sink<String> {
    override fun a(x: String?): String { val sb = StringBuilder(); sb.append(x).append(x?.length); for (c in x ?: "zz") sb.append(c.uppercaseChar()); return sb.toString() + (x ?: pre).length + (x?.isEmpty() == true) }
    override fun b(x: String?, y: String?): Boolean = x == y || x == pre || pre == y
    override fun c(x: String?): String? = when (x) { "a", "b" -> x + x; null -> pre; else -> null }
    override fun d(x: String?, type: String?): Int = (x?.length ?: 0) + if (type is String) type.length else 50
}
class L : Sink<Long> { override fun a(x: Long?): String = "${x == 3L} ${x != null && x > 2} ${3L == x} ${x?.plus(1L) == 4L}"; override fun b(x: Long?, y: Long?): Boolean = if (x != null && y != null) x < y else x == y; override fun c(x: Long?): Long? = if (x == 0L) null else x; override fun d(x: Long?, type: Long?): Int = (x ?: type)?.toInt() ?: -1 }
fun main() {
    val i = I(1); println(i.a(4)); println(i.a(null)); println(i.b(3, 3)); println(i.b(null, null)); println(i.b(null, 3)); i.f = 7; println(i.b(3, 3)); println(i.c(9)); println(i.c(2)); println(i.c(null)); try { i.c(5) } catch (e: IllegalArgumentException) { println(e.message) }; println(i.d(3, 4)); println(i.d(null, null)); println(i.d(null, 2))
    val s = S("pp"); println(s.a("q")); println(s.a(null)); println(s.a("")); println(s.b("x", "y")); println(s.b("pp", null)); println(s.b(null, "pp")); println(s.b(null, null)); println(s.c("a")); println(s.c(null)); println(s.c("k")); println(s.d("abc", null)); println(s.d(null, "k"))
    val l = L(); println(l.a(3)); println(l.a(null)); println(l.b(1, 2)); println(l.b(null, null)); println(l.c(0)); println(l.c(8L)); println(l.d(null, 4)); println(l.d(null, null))
    val k: Sink<Int> = i; var v: Int? = 3; println(k.c(v)); v = null; println(k.c(v)); println(i.c(v)); val n = 7; println(i.c(n)); println(i.c(i.c(3))); println(i.c(i.f)); println(i.c(if (n > 3) 1 else null)); println(i.c("12".toIntOrNull()))
}
