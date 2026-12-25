// P-487: a member extension on `T?`, two type parameters, a bound, a class of its own as the type argument.
interface Codec<T> { fun T?.enc(): String; fun dec(s: String): T?; fun two(a: T?, b: T): T? }
class IC : Codec<Int> { override fun Int?.enc(): String = if (this == null) "-" else "${this + 1}"; override fun dec(s: String): Int? = s.toIntOrNull(); override fun two(a: Int?, b: Int): Int? = a?.plus(b); fun t(x: Int?) = x.enc() }
interface Named { val name: String }
interface NS<T : Named> { fun get(): T?; fun put(x: T?): String }
class Nm(override val name: String) : Named
class NSI(var c: Nm?) : NS<Nm> { override fun get(): Nm? = c; override fun put(x: Nm?): String { c = x; val old = c?.name; return old ?: "none" } }
interface Two<K, V> { fun get(k: K?): V?; fun swap(v: V?): K? }
class TI : Two<String, Int> { override fun get(k: String?): Int? = k?.length; override fun swap(v: Int?): String? = v?.toString() }
abstract class TH<V> : Two<String, V> { override fun swap(v: V?): String? = if (v == null) null else "$v" }
class TIL : TH<List<Int>>() { override fun get(k: String?): List<Int>? = k?.let { listOf(it.length) } }
class Rec(val left: Rec?, val v: Int) : Iterable2<Rec> { override fun nxt(): Rec? = left; fun depth(): Int { var n = 0; var c: Rec? = this; while (c != null) { n++; c = c.nxt() }; return n } }
interface Iterable2<T> { fun nxt(): T? }
fun main() {
    val c = IC(); println(c.t(3)); println(c.t(null)); with(c) { println(4.enc()); println(null.enc()) }; println(c.dec("12")); println(c.dec("x")); println(c.two(1, 2)); println(c.two(null, 2)); val i: Codec<Int> = c; println(i.dec("7")?.plus(1)); println(i.two(3, 4))
    val n = NSI(Nm("a")); println(n.get()?.name); println(n.put(null)); println(n.get()?.name); println(n.put(Nm("b"))); val ns: NS<Nm> = n; println(ns.get()?.name); println(ns.put(null))
    val t = TI(); println(t.get("abc")); println(t.get(null)); println(t.swap(4)); println(t.swap(null)); val l = TIL(); println(l.get("ab")); println(l.swap(listOf(1))); println(l.swap(null)); val tl: Two<String, List<Int>> = l; println(tl.get(null)); println(tl.swap(listOf()))
    println(Rec(Rec(null, 1), 2).depth())
}
