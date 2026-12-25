// P-487: `val` / `var` overrides of a `T?` property: constructor properties, accessors, `by lazy`, data class, open class, enum, object, companion (also one with effects), references.
interface Slot<T> { val last: T?; var cur: T? }
class A(override val last: Int?, override var cur: Int?) : Slot<Int> { fun bump() { cur = cur?.plus(1); cur = cur ?: last } }
class B(var b: Int?) : Slot<Int> { override val last: Int? get() = b; override var cur: Int? get() = b?.times(2); set(v) { b = v?.plus(1) } }
class C : Slot<String> { override val last: String? = "k"; override var cur: String? = null }
class D(override val last: List<Int>?, override var cur: List<Int>?) : Slot<List<Int>>
class L : Slot<Int> { override val last: Int? by lazy { 5 }; override var cur: Int? = 1 }
data class E(override val last: Int?, override var cur: Int?) : Slot<Int>
abstract class Base<T>(open val v: T?) { abstract var m: T? }
class Sub(override val v: Int?) : Base<Int>(1) { override var m: Int? = v; fun sum() = (v ?: 0) + (super.v ?: 0) }
enum class En(override val last: Int?) : Slot<Int> { X(1), Y(null); override var cur: Int? get() = last; set(v) {} }
object Ob : Slot<Int> { override val last: Int? = 3; override var cur: Int? = null }
class Cmp { companion object : Slot<Int> { override val last: Int? = 4; override var cur: Int? = null } }
fun show(s: Slot<Int>) { print("${s.last} ${s.cur}; "); s.cur = 10; print(s.cur); s.cur = null; print(" ${s.cur == null}"); s.cur = s.last; println(" ${s.cur ?: "-"}") }
fun main() {
    lazyCompanion()
    val a = A(1, null); a.bump(); println(a.cur); a.cur = 5; a.bump(); println(a.cur!! + a.last!!); a.cur = null; println(a.cur); show(a); show(A(null, 2))
    val b = B(3); println(b.cur); b.cur = 7; println(b.last); println(b.b); show(b); b.cur = null; println(b.cur)
    val c = C(); println(c.last?.length); c.cur = "x"; println("${c.cur}${c.last}"); val cs: Slot<String> = c; cs.cur = null; println(cs.cur)
    val d = D(listOf(1), null); println(d.last); println(d.cur); d.cur = d.last; println(d.cur?.size); val ds: Slot<List<Int>> = d; println(ds.last); ds.cur = null; println(ds.cur == null)
    val e = E(1, null); println(e); println(e == E(1, null)); println(e.copy(cur = 3)); val (x, y) = e; println("$x $y"); show(e); println(e.hashCode() == E(1, 1).hashCode())
    val s = Sub(4); println(s.v); println(s.m); println(s.sum()); s.m = 9; val bs: Base<Int> = s; println(bs.v); println(bs.m); bs.m = null; println(s.m)
    show(En.X); show(En.Y); println(En.X.last); show(Ob); println(Ob.last?.plus(1)); Ob.cur = 2; println(Ob.cur); show(Cmp); println(Cmp.last); println(L().last)
    a.cur = 1; val r2: (A) -> Int? = A::last; println(r2(a)); val r3: (Slot<Int>) -> Int? = Slot<Int>::last; println(r3(a)); a.cur = 8
}
fun mk(): Int? { println("init"); return 6 }
class Lazy2 { companion object : Slot<Int> { override val last: Int? = mk(); override var cur: Int? = mk()?.plus(1) } }
fun lazyCompanion() { println(Lazy2.last); println(Lazy2.cur?.plus(1)); Lazy2.cur = 5; println(Lazy2.cur); show(Lazy2) }
