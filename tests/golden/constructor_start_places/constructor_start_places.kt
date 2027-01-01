// P-884: every place that a constructor call can stand in, arguments that throw, and the superclasses of several levels
fun log(s: String): Int { println(s); return s.length }
fun boom(): Int = throw IllegalStateException("boom")
var counter = 0
class A(val n: Int) { companion object { init { println("A") } } }
class B(val n: Int) { private companion object { val k = log("B") } ; fun k() = k }
class Out1 { val a = C1(log("field")); var v = C2(counter); companion object { val inside = C3(log("in companion")) } }
class C1(val n: Int) { companion object { init { println("C1") } } }
class C2(val n: Int) { companion object { init { counter = 5 } } }
class C3(val n: Int) { companion object { init { println("C3") } } }
object Obj { val c = C4(log("object field")); fun f(k: Int) = C5(k + log("object fn")) }
class C4(val n: Int) { companion object { init { println("C4") } } }
class C5(val n: Int) { companion object { init { println("C5") } } }
enum class E(val c: C6) { X(C6(3)); fun g() = C7(log("enum fn")) }
class C6(val n: Int)
class C7(val n: Int) { companion object { init { println("C7") } } }
fun interface F { fun f(): Int }
class C8(val f: F, val n: Int) { companion object { init { println("C8") } } }
class Loop1(val n: Int) { companion object { val zero = Loop1(0); val one = Loop1(log("one")) }; operator fun plus(o: Loop1) = Loop1(n + o.n + log("plus")) }
sealed interface Res { data class Ok(val v: Int) : Res { companion object { init { println("Ok") } } }; class Err(val m: String) : Res { companion object { init { println("Err") } } } }
fun res(ok: Boolean): Res = if (ok) Res.Ok(log("ok")) else Res.Err("e${log("err")}")
abstract class Abs(val n: Int) { abstract fun f(): Int; companion object { init { println("Abs") } } }
class Impl(n: Int, private val m: Int) : Abs(n * 2) { override fun f() = n + m }
class Two(a: Int) : Mid(log("two $a")) { constructor() : this(log("two this")) }
open class Mid(a: Int) : Top1(log("mid $a")) 
open class Top1(val t: Int) { companion object { init { println("Top1") } } }
class Broken(val n: Int) { companion object { init { boom() } } }
class Lazy1(val n: Int) { companion object { val z by lazy { log("lazy") }; init { println("Lazy1") } } }
class NN(val s: String) { companion object { init { println("NN") } } }
class Div(val n: Int) { companion object { init { println("Div") } } }
class Idx(val n: Int) { companion object { init { println("Idx") } } }
class Cast(val s: String) { companion object { init { println("Cast") } } }
class Gen<T : Any>(val v: T, val w: List<T>) { companion object { init { println("Gen") } } }
fun <T : Any> gen(v: T) = Gen(v.also { log("g") }, listOf(v))
class Late { lateinit var x: LA; fun set() { x = LA(log("la")) } }
class LA(val n: Int) { companion object { init { println("LA") } } }
fun main() {
    println("-- member"); val o = Out1(); println(o.a.n + o.v.n); println(Out1.inside.n)
    println("-- object"); println(Obj.c.n); println(Obj.f(1).n); println(E.X.g().n)
    println("-- sam"); println(C8({ log("sam") }, log("arg")).f.f())
    println("-- operator"); println((Loop1.one + Loop1(log("x")) + Loop1.zero).n)
    println("-- sealed"); println((res(true) as Res.Ok).v); println((res(false) as Res.Err).m)
    println("-- abstract"); println(Impl(log("impl"), log("m")).f())
    println("-- levels"); println(Two().t)
    for (i in 0..1) try { Broken(log("no")) } catch (e: Throwable) { println(e is ExceptionInInitializerError) }
    println(Lazy1(log("l1")).n + Lazy1.z)
    val nul: String? = if (counter > 100) "x" else null
    try { NN(nul!!) } catch (e: NullPointerException) { println("npe") }
    val zero = counter - counter
    try { Div(1 / zero) } catch (e: ArithmeticException) { println("div") }
    try { Idx(listOf(1)[3]) } catch (e: IndexOutOfBoundsException) { println("idx") }
    val any: Any = 3
    try { Cast(any as String) } catch (e: ClassCastException) { println("cast") }
    println("-- generic"); println(gen("s").w)
    val l = Late(); l.set(); println(l.x.n)
    val arr = arrayOf(A(log("e1")), A(log("e2"))); println(arr.size); println(B(log("b")).k())
    val f: (Int) -> A = ::A; println(f(3).n)
}
