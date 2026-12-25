// P-491: the same for `Seg?` of a value class with several properties.
value class Seg(val a: Int, val b: Int)
fun interface Src<T> { fun next(): T? }
fun interface Cb<T> { fun on(x: T?): Boolean }
fun load(k: Int): Seg? = if (k > 0) Seg(k, 2) else null
fun ld(): Seg? = load(4)
fun isN(x: Seg?): Boolean = x == null
fun main() {
    println(Src<Seg> { Seg(1, 2) }.next()?.b); println(Src<Seg> { null }.next() == null); println(Src<Seg> { load(3) }.next()?.a); println(Cb<Seg> { it == null }.on(null)); println(Cb<Seg> { it?.a == 1 }.on(Seg(1, 1)))
    println(Src(::ld).next()?.a); println(Cb(::isN).on(null)); println(Cb<Seg> { x -> if (x != null) x.a + x.b == 5 else false }.on(Seg(2, 3)))
}
