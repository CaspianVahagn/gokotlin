// P-480: `Src<A> by s` of an interface with a `T?` and a `var`: the setter that the compiler makes for the delegation.
interface Src<T> { fun get(): T?; fun put(x: T?): String; val v: T?; var m: T? }
class L<T>(override val v: T?) : Src<T> { override fun get(): T? = v; override fun put(x: T?) = "$x"; override var m: T? = null }
class D2<A>(val s: Src<A>) : Src<A> by s
interface M<T> : Src<T> { fun g2(): T? = get() }
class LM<T>(override val v: T?) : M<T> { override fun get(): T? = v; override fun put(x: T?) = "$x"; override var m: T? = null }
interface Gen { var slot: Int }
class Impl(override var slot: Int) : Gen
class Del(val g: Gen) : Gen by g
class View(val g: Gen) : Gen by g

fun main() { val m: M<Int> = LM(3); println(m.get()); println(m.g2()); println(m.v); m.m = 5; println(m.m?.plus(1)); println(m.put(4)); val f: () -> Int? = m::g2; println(f()); val d2 = D2(L(1)); println(d2.get()); d2.m = 4; println(d2.m)
    val d = Del(Impl(1)); d.slot = 5; println(d.g.slot); val w = View(d); w.slot = 6; println(d.slot)
}
