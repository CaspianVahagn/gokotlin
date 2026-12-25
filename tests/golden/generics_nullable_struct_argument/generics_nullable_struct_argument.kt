// P-491: `Seg?` of a value class with several properties as the type argument of a declaration with a `T?`: rt.Opt[*Seg], read as the box.
value class Seg(val a: Int, val b: Int)
class Gen<T>(val v: T?) { fun opt(): T? = v; fun isN(x: T?): Boolean = x == null }
fun <T> id(x: T?): T? = x
fun take(s: Seg?): Int = s?.a ?: -1
fun mk(): Seg? = Seg(5, 6)
fun main() {
    val g = Gen<Seg?>(Seg(1, 2)); println(take(g.opt())); val s: Seg? = id<Seg?>(Seg(3, 4)); println(s?.b); println(g.opt() == null); println(g.v?.a); val l: List<Seg?> = listOf(g.opt()); println(l.size); println(g.isN(mk())); println("${g.opt()?.b}"); if (g.opt() != null) println("some"); println(Gen<Seg?>(null).opt()?.a)
}
