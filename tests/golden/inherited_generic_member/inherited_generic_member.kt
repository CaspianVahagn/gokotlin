// P-480: the members with a `T?` that a class inherits from a generic supertype (`class Sub : Src<Int>()`, `Sub(4).get()`): calls, properties, setters, `super`, references.
open class Src<T>(open val v: T?) { open fun get(): T? = v; fun put(x: T?): String = "$x"; val w: T? = v; var m: T? = null; var c: T? = null; set(x) { field = x }; fun two(a: T, b: T?): T? = b ?: a }
class Dog(val n: String)
class Sub(v: Int?) : Src<Int>(v) { fun own(): Int { m = 9; val g = get(); return (g ?: 0) + (super.get() ?: 0) + (m ?: 0) } }
class SubS(v: String?) : Src<String>(v)
class SubD(v: Dog?) : Src<Dog>(v)
class SubG<A>(v: A?) : Src<A>(v) { fun inner(): A? = get(); fun again(x: A?): String { m = x; return put(x) + put(m) } }
class SubSub(v: Long?) : Src2(v)
open class Src2(v: Long?) : Src<Long>(v)
fun main() {
    val s = Sub(4); println(s.get()); println(s.v); println(s.w); println(s.put(3)); println(s.put(null)); val n: Int? = s.get(); println(n?.plus(1)); println(SubS("q").get()?.length)
    println(SubG(5).get()); println(SubG("a").put("b")); println(SubG(5).inner()); println(SubG(7).again(null)); println(SubG(7).again(8))
    s.m = 3; println(s.m); s.m = null; println(s.m == null); s.c = 4; println(s.c?.plus(1)); println(s.own()); println(s.m!! + 1)
    println(SubD(Dog("x")).get()?.n); println(SubD(null).v == null); println(SubSub(3L).get()); println(SubSub(3L).two(1L, null)); println(SubSub(3L).two(1L, 2L)); println(SubSub(null).get() ?: "none")
    val f: () -> Int? = s::get; println(f()); val a: Any? = s.get(); println(a); val l = listOf(s.get(), SubG(1).get()); println(l); val b: Src<Int> = s; println(b.get())
    if (s.get() != null) println("nn"); val d = SubD(Dog("z")); d.m = Dog("k"); println(d.m?.n); println(when (val g = s.get()) { null -> "null"; 4 -> "four"; else -> "$g" })
}
