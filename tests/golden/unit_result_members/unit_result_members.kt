// P-662: the same for constructors, members, properties, interfaces, functions that take or return such a function, and back to () -> Unit.

class Lz<T>(val f: () -> T) { fun get(): T = f(); var g: () -> T = f; val h: () -> T get() = f
  fun on(k: () -> T): Int { k(); return 1 }
  fun self(): () -> T = { println("self"); f() } }
open class Base<T>(val f: () -> T) { open fun run(k: () -> T): T { f(); return k() } }
class Sub : Base<Unit>({ println("sub") })
class Sub2(x: () -> Unit) : Base<Unit>(x)
object Ob : Base<Unit>({ println("ob") })

fun <T> mk(x: T): () -> T = { println("mk"); x }
fun <T> high(k: (() -> T) -> Int, x: T): Int = k { println("hi"); x }
fun <T> hh(k: () -> () -> T) { k()() }
fun <T> id(x: T): T = x
fun <T> w(f: () -> T): Int { f(); return 9 }
fun <T> run2(f: () -> T): T = f()
fun <T> dflt(x: T, f: () -> T = { println("dflt"); x }): T = f()
fun <T> lst(fs: List<() -> T>): Int { for (f in fs) f(); return fs.size }
fun take(f: () -> Unit) = f()
class Cell<T> { var cb: (() -> T)? = null; fun fire(): T? = cb?.invoke() }
interface Q<T> { val f: () -> T; fun each(k: (T) -> T): Int }
class Qi<T>(override val f: () -> T, val x: T) : Q<T> { override fun each(k: (T) -> T): Int { k(x); return 5 } }
fun main() {
    val l = Lz { println("x") }
    l.get(); l.f(); println(l.f()); l.g(); l.h(); l.on { println("on") }
    val f = l.f; f(); take(l.f); take(l.g); run2(l.f); run2(l.h)
    l.g = { println("new g") }; l.g()
    l.g = f; l.g()
    l.self()()
    take(l.self())
    run2(l::get); val lg: () -> Unit = l::get; lg()
    val s = Sub(); s.f(); s.run { println("k") }; val sf = s.f; sf(); s.run(f)
    Sub2 { println("s2") }.f(); Sub2(f).run(f)
    Ob.f(); Ob.run(::p)
    mk(Unit)(); val m = mk(Unit); m(); take(mk(Unit)); run2(mk(Unit))
    println(high({ it(); 3 }, Unit)); println(high({ h -> take(h); 4 }, Unit))
    hh { { println("hh") } }; hh { println("o"); ::p }
    id({ println("id") })()
    val wr: (() -> Unit) -> Int = ::w; println(wr { println("wr") })
    val rr: (() -> Unit) -> Unit = ::run2; rr { println("rr") }
    val ir: (Unit) -> Unit = ::id; ir(Unit); println(ir(Unit))
    dflt(Unit); dflt(Unit) { println("given") }
    println(lst(listOf({ println("l1") }, { println("l2") })))
    val q: Q<Unit> = Qi({ println("q") }, Unit); q.f(); println(q.each { println(it) }); take(q.f)
    val tk: (Unit) -> Int = { u -> println(u); 3 }; println(tk(Unit))
}
fun p() { println("p") }
