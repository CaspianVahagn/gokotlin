// P-487: `Seg?` of a value class with several properties overriding a `T?`: rt.Opt[Seg], also as a result (not the `(Seg, bool)` of P-374: the interface method returns the Opt).
value class Seg(val a: Int, val b: Int) { fun len() = b - a }
interface Source<T> { fun next(): T?; fun put(x: T?): String; var cur: T? }
class SS(var v: Seg?) : Source<Seg> { override fun next(): Seg? = v; override fun put(x: Seg?): String = "${x?.len()} ${x == v} ${x ?: "none"}"; override var cur: Seg? = v }
open class SO : Source<Seg> { override fun next(): Seg? = Seg(1, 2); override fun put(x: Seg?): String = "$x"; override var cur: Seg? get() = null; set(v) { println("set $v") } }
class SP : SO() { override fun next(): Seg? { val s = super.next() ?: return null; return Seg(s.a, s.b + 1) } }
fun main() {
    val s = SS(Seg(1, 5)); println(s.next()?.len()); println(s.next()!!.a); println(s.put(Seg(1, 5))); println(s.put(null)); println(s.cur); s.cur = null; println(s.cur); val i: Source<Seg> = s; println(i.next()); i.cur = Seg(3, 4); println(i.cur?.b); println(s.cur == Seg(3, 4))
    s.v = null; println(s.next()); println(i.next() == null); println(SP().next()); val o: SO = SP(); println(o.next()?.b); o.cur = Seg(0, 1); println(o.put(o.next())); val f: () -> Seg? = o::next; println(f())
}
