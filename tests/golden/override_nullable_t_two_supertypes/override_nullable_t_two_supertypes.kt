// P-487: the same member with a `T?` in two supertypes, an inherited implementation, default members, properties of an open generic class with `super`.
interface Source<T> { fun next(): T?; val v: T? }
interface Other<T> { fun next(): T?; val v: T? }
interface Nx { fun next(): Int? }
class A : Source<Int>, Other<Int> { override fun next(): Int? = 1; override val v: Int? = 2 }
abstract class Bs : Source<Int> { override fun next(): Int? = 5 }
class B : Bs(), Other<Int> { override val v: Int? get() = next() }
interface Both : Source<Int>, Other<Int>
class C : Both { override fun next(): Int? = 3; override val v: Int? = null }
interface Def<T> { fun d(): T? = null; val e: T? get() = d() }
class D : Def<Int>; class E : Def<String> { override fun d(): String? = "e" }
object O : Def<Long> { override val e: Long? = 8 }
open class P<T> { open var x: T? = null; open fun set(t: T?) { x = t } }
class Q : P<Int>() { override var x: Int? = 1; override fun set(t: Int?) { super.set(t); x = (super.x ?: 0) + (t ?: 10); super.x = t } }
class R : P<Int>() { override var x: Int? get() = super.x; set(v) { super.x = v?.plus(1) } }
fun main() { val a = A(); println(a.next()); println(a.v); val s: Source<Int> = a; val o: Other<Int> = a; println("${s.next()} ${o.next()} ${s.v} ${o.v}"); println(B().next()); println(B().v); val b: Both = C(); println(b.next()); println(b.v); val bb: Other<Int> = B(); println(bb.v)
    println(D().d()); println(D().e); println(E().d()); println(E().e?.length); println(O.e); println(O.d()); val df: Def<Int> = D(); println(df.e); val dl: Def<Long> = O; println(dl.e?.plus(1))
    val q = Q(); println(q.x); q.set(4); println(q.x); q.set(null); println(q.x); val p: P<Int> = q; p.set(1); println(p.x); p.x = null; println(q.x); val r = R(); r.x = 4; println(r.x); r.set(null); println(r.x); r.set(9); println((r as P<Int>).x)
}
