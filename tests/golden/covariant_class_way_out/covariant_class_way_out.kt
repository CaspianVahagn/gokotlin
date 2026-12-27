// P-781: the ways out that the messages of golden covariant_class_unsupported name
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
class Circle(val r: Int) : Shape { override fun area(): Int = 3 * r * r }
class Box<out T>(val v: T)
class Counter<out T>(val v: T) { var n = 0 }
class Bag<out T>(val items: List<T>)
sealed class Res<out T>
class Ok<T>(val v: T) : Res<T>()
sealed class Opt<out T> { abstract fun get(): T; fun failed(): Boolean = this is None; fun orNull(): T? = when (this) { is Some -> v; is None -> null } }
class Some<T>(val v: T) : Opt<T>() { override fun get(): T = v }
class None<T>(val why: String) : Opt<T>() { override fun get(): T = throw IllegalStateException(why) }
interface Source<out T> { fun next(): T }
class Squares : Source<Shape> { override fun next(): Shape = Sq(2) }
open class Cell<out T>(val v: T)
class CountCell<T>(val n: Int, v: T) : Cell<T>(v)
fun count(c: Cell<Any>): Int = if (c is CountCell) c.n else 0
inline fun <reified T> made(t: T): Box<T> = Box(t)
fun take(b: Box<Shape>): Int = b.v.area()
fun result(b: Box<Sq>): Box<Shape> = Box<Shape>(b.v)
fun isOk(r: Res<Shape>): Boolean = r is Ok
fun option(n: Int): Opt<Int> = if (n > 0) Some(n) else None("n")
fun read(s: Source<Shape>): Int = s.next().area()
fun call(f: () -> Box<Shape>): Int = take(f())
fun items(b: Bag<Shape>): Int = b.items.sumOf { it.area() }

fun main() {
    val b = Box(Sq(3))
    val made: Box<Shape> = made<Shape>(Sq(1))
    println(take(Box<Shape>(b.v))); println(take(result(b))); println(take(made))
    val maybe: Box<Sq>? = b; val wide: Box<Shape>? = maybe?.let { Box<Shape>(it.v) }; println(wide?.v?.area())
    val nested = Box(Box(Sq(1))); val wideNested: Box<Box<Shape>> = Box<Box<Shape>>(Box<Shape>(nested.v.v)); println(take(wideNested.v))
    val counter: Counter<Shape> = Counter<Shape>(Sq(1)); counter.n++; println(counter.n)
    val bs = listOf(b); val xs: List<Box<Shape>> = bs.map<Box<Sq>, Box<Shape>> { Box<Shape>(it.v) }; println(take(xs[0]))
    val first = Box<Shape>(Sq(3)); println(first in listOf(first))
    val m = mapOf(1 to b); val wideMap: Map<Int, Box<Shape>> = m.mapValues<Int, Box<Sq>, Box<Shape>> { Box<Shape>(it.value.v) }; println(wideMap[1]?.v?.area())
    val p = Pair(b, 1); val widePair: Pair<Box<Shape>, Int> = Pair(Box<Shape>(p.first.v), p.second); println(take(widePair.first))
    val ok: Res<Shape> = Ok<Shape>(Sq(1)); println(isOk(ok)); println(option(1).orNull()); println(option(0).orNull())
    println(read(Squares())); println(read(object : Source<Shape> { override fun next(): Shape = Sq(1) }))
    val f = { b }; println(call { Box<Shape>(f().v) })
    val shape: Box<Shape> = Box(Sq(3)); println((shape.v as Sq).s)
    val res: Res<Shape> = Ok(Sq(3)); println((res as? Ok<Shape>)?.let { (it.v as Sq).s })
    println(count(CountCell(4, 1))); println(count(Cell(1))); println(option(0).failed())
    var bag: Bag<Shape> = Bag(listOf(Circle(1))); println(items(bag))
    val squares = Bag(listOf(Sq(4)))
    bag = Bag(squares.items)
    println(squares.items.map { it.s }); println(items(bag))
}
