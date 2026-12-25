// P-487: a second level of overrides, an interface between, default bodies, `super`, `by`, abstract classes, a generic class that keeps the parameter or passes `List<A>`.
interface Source<T> { fun next(): T?; fun put(x: T?): T? = x }
interface IntSource : Source<Int> { override fun next(): Int? }
interface DefSource : Source<Int> { override fun next(): Int? = 42; fun twice(): Int? = next()?.times(2) }
class I1 : IntSource { override fun next(): Int? = 1 }
class I2 : DefSource
class I3 : DefSource { override fun next(): Int? = super.next()?.plus(1) }
open class A : Source<Int> { override fun next(): Int? = 10; override fun put(x: Int?): Int? = x?.plus(1); fun self() = next() }
class B : A() { override fun next(): Int? = super.next()?.plus(1); override fun put(x: Int?): Int? = super.put(x) ?: -1 }
class B2 : A()
abstract class Ab : Source<Int> { fun use(): Int = next() ?: 0; abstract fun other(): Int? }
class B3 : Ab() { override fun next(): Int? = 3; override fun other(): Int? = next() }
abstract class Abs2 : Ab() { abstract override fun next(): Int? }
class B4 : Abs2() { override fun next(): Int? = null; override fun other(): Int? = 1 }
class G<A>(val a: A?) : Source<A> { override fun next(): A? = a }
class Gl<A>(val a: List<A>?) : Source<List<A>> { override fun next(): List<A>? = a; override fun put(x: List<A>?): List<A>? = x ?: a }
class Gx<A>(val a: A) : Source<Int> { override fun next(): Int? = a.hashCode() }
class Del(val s: Source<Int>) : Source<Int> by s
class Del2(s: Source<Int>) : Source<Int> by s { override fun next(): Int? = 77 }
class Del3(s: A) : IntSource by I1()
abstract class GBase<T> { abstract fun get(): T?; open fun def(): T? = null; fun show(): String = "${get()} ${def()}" }
class GInt : GBase<Int>() { override fun get(): Int? = 5; override fun def(): Int? = super.def() ?: 6 }
open class GMid<K> : GBase<K>() { override fun get(): K? = null }
class GMidS : GMid<String>() { override fun get(): String? = "s"; override fun def(): String? = super.get() }
fun all(s: Source<Int>) = "${s.next()} ${s.put(1)} ${s.put(null)}"
fun main() {
    println(all(I1())); println(all(I2())); println(all(I3())); println(all(A())); println(all(B())); println(all(B2())); println(all(B3())); println(all(B4())); println(all(G(4))); println(all(Gx("a")).length > 3)
    println(all(Del(B()))); println(all(Del2(B()))); println(all(Del3(A())))
    val i: IntSource = I1(); println(i.next()?.plus(1)); println(i.put(3)); println(i.put(null) == null); println(I2().next()); println(I2().twice()); println(I3().twice()); println(I2().put(null)); val de: DefSource = I3(); println(de.next()); println(de.put(8))
    println(A().self()); println(B().self()); println(B2().next()?.plus(1)); println(B2().put(2)); val a: A = B(); println(a.next()); println(a.put(null)); println(B3().use()); println(B4().use()); println(B4().next()); val ab: Ab = B3(); println(ab.next()); println(ab.other()); val ab2: Abs2 = B4(); println(ab2.next())
    println(G("q").next()?.length); println(Gl(listOf(1)).next()); println(Gl<Int>(null).next()); println(Gl(listOf("a")).put(null)?.size); val gs: Source<List<String>> = Gl(listOf("z")); println(gs.next()?.first()); println(Gx(3).next()); println(Gx(3).put(null))
    println(Del(A()).next()); println(Del2(A()).next()); println(Del(A()).put(4)); println(Del3(A()).next())
    println(GInt().show()); println(GInt().get()); println(GMidS().show()); println(GMid<Int>().get()); val g: GBase<Int> = GInt(); println(g.get()?.plus(1)); println(GMidS().get()?.length)
}
