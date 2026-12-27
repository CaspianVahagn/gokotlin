// P-781: an object that exists with another type argument is none of the wider type in Go, and it is not copied: a diagnostic with a way out (golden covariant_class_way_out). The smart cast: golden covariant_class_smart_casts_unsupported
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
class Box<out T>(val v: T)
class Counter<out T>(val v: T) { var n = 0 }
sealed class Res<out T>
class Ok<T>(val v: T) : Res<T>()
sealed class Opt<out T> { abstract fun get(): T }
class Some<T>(val v: T) : Opt<T>() { override fun get(): T = v }
class None(val why: String) : Opt<Nothing>() { override fun get(): Nothing = throw IllegalStateException(why) }
interface Source<out T> { fun next(): T }
class Squares : Source<Sq> { override fun next(): Sq = Sq(2) }
inline fun <reified T> made(t: T): Box<T> = Box(t)
fun take(b: Box<Shape>): Int = b.v.area()
fun result(b: Box<Sq>): Box<Shape> = b
fun isOk(r: Res<Shape>): Boolean = r is Ok
fun option(n: Int): Opt<Int> = if (n > 0) Some(n) else None("n")
fun read(s: Source<Shape>): Int = s.next().area()
fun call(f: () -> Box<Shape>): Int = take(f())

fun main() {
    val b = Box(Sq(3))
    val c: Box<Shape> = b
    println(take(b)); println(take(c)); println(take(made(Sq(1))))
    val maybe: Box<Sq>? = b; val wide: Box<Shape>? = maybe; println(wide)
    val nested = Box(Box(Sq(1))); val wideNested: Box<Box<Shape>> = nested; println(wideNested)
    val counter = Counter(Sq(1)); val wideCounter: Counter<Shape> = counter; println(wideCounter.n)
    val xs: List<Box<Shape>> = listOf(b).let { bs -> bs }; println(xs.size); println(b in xs)
    val m = mapOf(1 to b); val wideMap: Map<Int, Box<Shape>> = m; println(wideMap.size)
    val p = Pair(b, 1); val widePair: Pair<Box<Shape>, Int> = p; println(widePair.second)
    val ok: Res<Sq> = Ok(Sq(1)); println(isOk(ok))
    println(read(Squares())); println(read(object : Source<Sq> { override fun next(): Sq = Sq(1) }))
    val f = { b }; println(call(f)); println(b as Box<Shape>)
    val shape: Box<Shape> = Box(Sq(3)); println((shape as Box<Sq>).v.s)
    val res: Res<Shape> = Ok(Sq(3)); println((res as? Ok<Sq>)?.v?.s)
}
