// P-487: that null in every place an rt.Opt is stored: setter, property, constructor, `return` in `try` / `when`, elvis, lambda, delegation, a local named `nil`.
interface Named { fun name(): String }
class Dog(val n: String) : Named { override fun name() = n }
interface Src<T> { fun next(): T?; fun put(x: T?): String; var cur: T? }
fun <T> show(x: T?): String = if (x == null) "null!" else "v$x"
fun <T> two(x: T?, y: T?): Boolean = x == y
class Box<T>(var v: T?) { fun set(x: T?) { v = x }; fun get(): T? = v; fun or(x: T?): T? = v ?: x }
open class Cell<T>(open var v: T?) { open fun swap(x: T?): T? { val o = v; v = x; return o } }
class IntCell(xs: List<Int>) : Cell<Int>(xs.getOrNull(5)) { override fun swap(x: Int?): Int? { val o = super.swap(x); return o ?: emptyList<Int>().firstOrNull() } }
class A(val xs: List<Int>) : Src<Int> {
    override fun next(): Int? { try { return xs.getOrNull(9) } finally { print("f ") } }
    override fun put(x: Int?): String = show(x) + show(xs.getOrNull(0)) + show<Int>(xs.getOrNull(7))
    override var cur: Int? = xs.getOrNull(3)
        set(v) { field = xs.getOrNull(8) ?: v }
}
class D(val xs: List<Dog>) : Src<Dog> {
    override fun next(): Dog? = xs.firstOrNull()
    override fun put(x: Dog?): String = x?.name() ?: run { null } ?: "nodog"
    override var cur: Dog? get() = when (xs.size) { 0 -> run { null }; 1 -> xs.getOrNull(0); else -> xs.lastOrNull() }
        set(v) { println("set ${v?.name()}") }
}
class N(val xs: List<Named>) : Src<Named> {
    override fun next(): Named? = xs.firstOrNull()
    override fun put(x: Named?): String = x?.name() ?: "none"
    override var cur: Named? = null
}
class L(val xs: List<List<Int>>) : Src<List<Int>> {
    override fun next(): List<Int>? = xs.firstOrNull { it.size > 1 }
    override fun put(x: List<Int>?): String = "${x?.size}"
    override var cur: List<Int>? = xs.getOrNull(0)
}
class Any2(val xs: List<Any>) : Src<Any> {
    override fun next(): Any? = xs.getOrNull(0)
    override fun put(x: Any?): String = "$x"
    override var cur: Any? get() = run { null }
        set(v) { println(v ?: "nothing") }
}
class NI(val xs: List<Int?>) : Src<Int?> {
    override fun next(): Int? = xs.getOrNull(0)
    override fun put(x: Int?): String = "$x"
    override var cur: Int? = xs.firstOrNull()
}
class By(s: Src<Int>) : Src<Int> by s
fun main() {
    val a: Src<Int> = A(listOf(1)); val e = emptyList<Int>()
    println(a.next()); println(a.put(e.getOrNull(1))); println(a.cur); a.cur = 4; println(a.cur); a.cur = e.firstOrNull(); println(a.cur); a.cur = run { null }; println(a.cur)
    val b = A(listOf(1)); b.cur = e.lastOrNull(); println(b.cur); b.cur = e.maxOrNull() ?: 3; println(b.cur)
    println(show<Int>(listOf(5).getOrNull(1))); println(show(listOf(5).getOrNull(1))); println(show<Dog>(listOf(Dog("d")).getOrNull(1)).length); println(show<List<Int>>(run { null }))
    println(two(listOf(5).getOrNull(1), run { null })); println(two(listOf(5).getOrNull(0), 5))
    val bx = Box<Int>(e.firstOrNull()); println(bx.v); bx.v = listOf(4).firstOrNull(); println(bx.v); bx.v = run { null }; println(bx.get()); bx.set(listOf(1).getOrNull(4)); println(bx.or(e.getOrNull(0))); println(bx.or(listOf(6).getOrNull(0)))
    val bd = Box<Dog>(run { null }); bd.v = listOf(Dog("r")).firstOrNull(); println(bd.get()?.n); bd.set(run { null }); println(bd.or(emptyList<Dog>().firstOrNull())?.n)
    val c = IntCell(listOf(1)); println(c.v); println(c.swap(e.firstOrNull())); println(c.swap(3)); println((c as Cell<Int>).swap(run { null })); println(c.v)
    for (d in listOf(D(emptyList()), D(listOf(Dog("x"))), D(listOf(Dog("x"), Dog("y"))))) { println(d.next()?.n); println(d.cur?.n); println(d.put(d.xs.getOrNull(1))); d.cur = d.xs.getOrNull(1); d.cur = run { null } }
    val n = N(listOf(Dog("z"))); println(n.next()?.name()); println(n.put(n.xs.getOrNull(3))); n.cur = n.xs.firstOrNull(); println(n.cur?.name()); n.cur = run { null }; println(n.cur == null)
    val l = L(listOf(listOf(1), listOf(1, 2))); println(l.next()); println(l.put(l.xs.getOrNull(4))); println(l.cur); l.cur = l.xs.getOrNull(8); println(l.cur); println(L(emptyList()).next())
    val y = Any2(emptyList()); println(y.next()); println(y.cur); y.cur = y.xs.getOrNull(0); println(y.put(y.xs.firstOrNull())); println(Any2(listOf("s")).next())
    val ni = NI(listOf(null, 2)); println(ni.next()); println(ni.cur); ni.cur = ni.xs.getOrNull(1); println(ni.cur); println(ni.put(ni.xs.getOrNull(7))); println(NI(emptyList()).next()); println(NI(listOf(5)).cur)
    val by = By(a); println(by.put(e.firstOrNull())); by.cur = e.lastOrNull(); println(by.next())
    val f: (Int?) -> String = a::put; println(f(e.getOrNull(2))); val g: () -> Int? = { a.next() ?: e.firstOrNull() }; println(g())
    val nil: Int? = 3; println(show(nil)); println(a.put(nil)); val o = object : Src<Int> { override fun next(): Int? { val nil = 7; return nil }; override fun put(x: Int?): String { val nil = x; return b.put(nil) }; override var cur: Int? = nil }; println(o.next()); println(o.cur); println(o.put(2))
}
