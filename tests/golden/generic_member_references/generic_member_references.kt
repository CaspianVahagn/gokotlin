// P-480 (Q1183, Q1184): a member of a generic class whose signature has the `T?` of the class, through a star projection (`b.opt()` of a `Box<*>`) and as a bound or
// unbound reference (`Box(1)::opt`, `Box<Int>::opt`).
interface Named { fun name(): String }
class Dog(val n: String) : Named { override fun name() = n }
class Box<T>(val t: T?) {
    fun opt(): T? = t
    fun put(x: T?): String = if (x == null) "none" else "some $x"
    fun both(x: T, y: T?): T? = y ?: x
}
class Two<A, B>(val a: A?, val b: B) { fun first(): A? = a; fun second(): B = b; fun n(): Int? = 3 }
open class Src<T>(open val v: T?) { open fun get(): T? = v; open fun size(): Int = 1 }
class Sub(v: Int?) : Src<Int>(v)
interface Gen<T> { val item: T; fun next(): T; var slot: T }
class Impl(override val item: String?, override var slot: String?) : Gen<String?> { override fun next(): String? = item }
class ImplI(override val item: Int?, override var slot: Int?) : Gen<Int?> { override fun next(): Int? = item }
class Del<T>(val g: Gen<T>) : Gen<T> by g
fun f(b: Box<*>): Any? = b.opt()
fun fp(b: Box<*>): Any? = b.t
fun two(t: Two<*, *>): String = "${t.first()} ${t.second()} ${t.n()} ${t.a} ${t.b}"
fun src(s: Src<*>): Any? = s.get()
fun outN(b: Box<out Named>): String? = b.opt()?.name()
fun outN2(b: Box<out Named?>): String? = b.opt()?.name()
fun isNull(b: Box<*>): Boolean = b.opt() == null
fun <T> Box<T>.ext(): T? = opt()
fun mk(): Box<Int> { println("mk"); return Box(4) }
fun main() {
    println("${f(Box(1))} ${f(Box<Int>(null))} ${f(Box("a"))} ${f(Box(Dog("d")))is Named} ${fp(Box(2))} ${fp(Box<String>(null))} ${f(Box(listOf(1)))}")
    println(two(Two(1, "x"))); println(two(Two<Dog, Int?>(null, null)))
    println("${src(Sub(1))} ${src(Src("q"))} ${src(Src<Long>(null))} ${isNull(Box<Int>(null))} ${isNull(Box(1))}")
    println("${outN(Box(Dog("rex")))} ${outN(Box<Dog>(null))} ${outN2(Box<Dog?>(null))}")
    val o: () -> Int? = Box(1)::opt; println(o())
    val o2: () -> Int? = mk()::opt; println(o2()); println(o2())
    val o3: () -> Dog? = Box(Dog("a"))::opt; println(o3()?.name())
    val o4: () -> String? = Box<String>(null)::opt; println(o4())
    val o5: (Int?) -> String = Box(1)::put; println(o5(null) + o5(3))
    val o6: (Int, Int?) -> Int? = Box(1)::both; println("${o6(1, null)} ${o6(1, 2)}")
    val u: (Box<Int>) -> Int? = Box<Int>::opt; println(u(Box(9))); println(u(Box(null)))
    val u2: (Box<Int>, Int?) -> String = Box<Int>::put; println(u2(Box(9), null))
    val s: () -> Int? = Sub(4)::get; println(s())
    val x: Src<Int> = Sub(5); val s2 = x::get; println(s2())
    val g: Gen<Int?> = ImplI(3, null); println("${g.item} ${g.next()} ${g.slot}"); g.slot = 4; println(g.slot); val gn: () -> Int? = g::next; println(gn())
    val d = Del(Impl("i", "s")); println("${d.item} ${d.next()} ${d.slot}"); d.slot = null; println(d.slot); val di = Del(ImplI(1, 2)); di.slot = di.item; println("${di.slot} ${di.next()}")
    println(listOf(Box(1), Box<Int>(null)).map(Box<Int>::opt))
}
