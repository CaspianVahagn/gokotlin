// P-884: `new` starts the class before the arguments are evaluated: every form of a call, and what does not start before them
fun log(s: String): Int { println(s); return s.length }
fun boom(s: String): Int = throw IllegalStateException(s)
var counter = 0

class Own(val n: Int, val m: Int = 0) { companion object { init { println("Own") } } }
class This(val n: Int) { constructor() : this(log("this arg")); constructor(a: Int, b: Int) : this(a + b); companion object { init { println("This") } } }
open class Base(val n: Int) { companion object { init { println("Base") } } }
class Sub(n: Int) : Base(n)
class SubOwn(n: Int) : Base(log("super arg") + n) { companion object { val k = log("SubOwn") } }
open class Base2(val n: Int) { constructor(s: String) : this(log("base2 this $s")); companion object { init { println("Base2") } } }
class Sub2 : Base2 { constructor(k: Int) : super("s$k"); constructor() : this(log("sub2 this")) }
class Def(val a: Int, val b: Int = log("default b"), val c: Int = a + b) { companion object { init { println("Def") } } }
class Def2(val a: Int, val b: Int = log("default2 b")) { companion object { init { println("Def2") } } }
class Named(val a: Int, val b: Int) { companion object { init { println("Named") } } }
class Named2(val a: Int, val b: Int) { companion object { init { println("Named2") } } }
class Named3(val a: Int, val b: Int) { companion object { init { println("Named3") } } }
class In(val n: Int) { companion object { init { println("In") } } }
class Out(val i: In) { fun get() = i.n; companion object { init { println("Out") } } }
class Recv(val n: Int) { fun plus(k: Int) = n + k; companion object { init { println("Recv") } } }
class Ref(val n: Int) { companion object { init { println("Ref") } } }
data class Dt(val a: Int, val b: Int) { companion object { init { println("Dt") } } }
class Gen<T>(val v: T) { companion object { init { println("Gen") } } }
open class GenB<T>(val v: T) { companion object { init { println("GenB") } } }
class GenS<K>(k: K) : GenB<K>(k)
class Fail(val n: Int) { companion object { init { println("Fail") } } }
class FailParse(val n: Int) { companion object { init { println("FailParse") } } }
class Broken(val n: Int) { companion object { val x: Int = boom("broken") } }
class AppError(m: String, val k: Int) : Exception(m) { companion object { init { println("AppError") } } }
open class ObjBase(val n: Int) { companion object { init { println("ObjBase") } } }
open class LocBase(val n: Int) { companion object { init { println("LocBase") } } }
class Var(vararg val xs: Int) { companion object { init { println("Var") } } }
class Lam(val f: () -> Int) { companion object { init { println("Lam") } } }
class Read(val n: Int) { companion object { init { counter += 10 } } }
class Priv private constructor(val n: Int) { companion object { init { println("Priv") }; fun of(s: String) = Priv(log(s)) } }
class Ret(val n: Int) { companion object { init { println("Ret") } } }
class Cond(val n: Int) { companion object { init { println("Cond") } } }
class Loop(val n: Int) { companion object { init { println("Loop") } } }
class Nul(val s: String) { companion object { init { println("Nul") } } }
fun early(x: Int?): String { val r = Ret(x ?: return "early"); return "r${r.n}" }
inline fun mk(x: Int) = Inl(x)
class Inl(val n: Int) { companion object { init { println("Inl") } } }
inline fun mk2(x: Int) = Inl2(x + log("in body"))
class Inl2(val n: Int) { companion object { init { println("Inl2") } } }
val top = Top(log("top arg"))
class Top(val n: Int) { companion object { init { println("Top") } } }

fun main() {
    println("-- own"); println(Own(log("arg")).n)
    println("-- this"); This()
    println("-- super"); Sub(log("sub arg")); SubOwn(log("subown arg"))
    println("-- super string"); Sub2(); Sub2(3)
    println("-- defaults"); println(Def(log("a")).c); Def2(1)
    println("-- named"); Named(b = log("b"), a = log("aa")); Named2(b = log("b"), a = 1); Named3(a = log("a"), b = log("bb"))
    println("-- nested"); println(Out(In(log("in"))).get())
    println("-- receiver"); println(Recv(log("recv")).plus(log("plus")))
    println("-- ref"); val r = ::Ref; println("made"); println(r(log("ref arg")).n); println(listOf(1).map(::Ref).size)
    println("-- copy"); val d = Dt(log("d1"), 2); println(d.copy(b = log("copy")))
    println("-- generic"); println(Gen(log("g")).v); println(GenS("x${log("gs")}").v)
    println("-- fail"); try { Fail(boom("f")) } catch (e: IllegalStateException) { println(e.message) }; try { FailParse("x".toInt()) } catch (e: NumberFormatException) { println("nfe") }
    println("-- broken"); try { Broken(log("not evaluated")) } catch (e: ExceptionInInitializerError) { println(e.cause?.message) }; try { Broken(log("not evaluated")) } catch (e: NoClassDefFoundError) { println(e.message) }
    println("-- throw"); try { throw AppError("m", log("err")) } catch (e: AppError) { println(e.k) }
    println("-- object"); val o = object : ObjBase(log("obj arg")) { val q = log("obj init") }; println(o.n + o.q)
    println("-- local"); class L(n: Int) : LocBase(n); println(L(log("loc")).n)
    println("-- vararg"); println(Var(log("v1"), 2, log("v")).xs.size)
    println("-- lambda"); println(Lam { log("later") }.f())
    println("-- read"); println(Read(counter).n); println(counter)
    println("-- private"); Priv.of("priv")
    println("-- return"); println(early(null)); println(early(4))
    println("-- cond"); val n = counter; if (n > 100 && Cond(log("no")).n > 1) println("x"); if (n < 100 && Cond(log("yes")).n > 1) println("y")
    println("-- loop"); var i = 0; while (Loop(log("w$i")).n + i < 4) i++; println(i)
    println("-- elvis"); val s: String? = null; println(Nul(s ?: "d${log("nul")}").s)
    println("-- inline"); println(mk(log("inl")).n); println(mk2(log("inl2")).n)
    println("-- top"); println(top.n)
}
