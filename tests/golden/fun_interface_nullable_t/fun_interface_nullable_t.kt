// P-491: a lambda as a `fun interface` with a `T?` has the rt.Opt of the method; function references and values get an adapter.
fun interface Src<T> { fun next(): T? }
fun interface Cb<T> { fun on(x: T?): Boolean }
fun interface Map2<A, B> { fun map(a: A?, n: Int): B? }
fun interface Fmt<T> { fun fmt(x: T): String }
class Dog(val n: String)
fun use(s: Src<Int>): Int? = s.next()
fun load(): Int? = 12
fun main() {
    val s = Src<Int> { 5 }; println(s.next()); println(use { null }); println(use { 8 }); println(use(Src { listOf(1).getOrNull(3) }))
    var c = 0; val k = Src { if (c < 2) c++ else null }; while (true) { val x = k.next() ?: break; println(x) }
    val cb = Cb<String> { it == null }; println(cb.on(null)); println(cb.on("a")); val ci = Cb<Int> { x -> if (x == null) return@Cb true; x > 3 }; println(ci.on(null)); println(ci.on(4)); println(ci.on(1))
    val m = Map2<Int, String> { a, n -> a?.let { "$it$n" } }; println(m.map(1, 2)); println(m.map(null, 2)); val m2 = Map2<Dog, Dog> { a, _ -> a }; println(m2.map(Dog("d"), 0)?.n); println(m2.map(null, 0)?.n)
    val d = Src<Dog> { Dog("r") }; println(d.next()?.n); val l = Src<List<Int>> { null }; println(l.next()); val l2 = Src<List<Int>> { listOf(1) }; println(l2.next()?.size)
    val r: Src<Int> = Src(::load); println(r.next()); val f: () -> Int? = { 77 }; val sf: Src<Int> = Src(f); println(sf.next()); val fl: (Int?) -> Boolean = { it == 1 }; println(Cb(fl).on(1))
    val nn = Src<Int?> { null }; println(nn.next()); val xs = listOf<Src<Int>>(Src { 1 }, Src { null }, Src<Int> { 3 }); println(xs.map { it.next() }); println(xs.mapNotNull { it.next() }.sum())
    println(Fmt<Int?> { "$it" }.fmt(null)); val t = Src<Int> { try { "z".toInt() } catch (e: Exception) { null } finally { print("fin ") } }; println(t.next())
}
