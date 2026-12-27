// P-781: an object of a generic class of the program that is made where a wider type argument is expected is made with that one: Go has no variance, `*Box[*Sq]` is no `*Box[Shape]`
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
class Circle(val r: Int) : Shape { override fun area(): Int = 3 * r * r }
class Box<out T>(val v: T) { fun get(): T = v }
data class Entry<out K, out V>(val key: K, val value: V)
sealed class Res<out T>
class Ok<T>(val v: T) : Res<T>()
class Err(val m: String) : Res<Nothing>()
interface Source<out T> { fun next(): T }
class One<T>(val t: T) : Source<T> { override fun next(): T = t }
fun interface Sink<in T> { fun put(t: T): Int }
class Shelf(var top: Box<Shape>, val all: List<Box<Shape>> = listOf(Box(Sq(9))))

fun take(b: Box<Shape>): Int = b.v.area()
fun boxOf(n: Int): Box<Shape> = if (n > 1) Box(Sq(n)) else Box(Circle(n))
fun pick(n: Int): Box<Shape>? = when (n) { 0 -> null; 1 -> Box(Sq(1)); else -> Box(Circle(n)) }
fun <T> wrap(t: T): Box<T> = Box(t)
fun <T> any(t: T): Box<Any?> = Box(t)
fun load(n: Int): Res<Shape> = when { n > 1 -> Ok(Sq(n)); n == 1 -> Ok(Circle(n)); else -> Err("none") }
fun show(r: Res<Shape>): String = when (r) { is Ok -> "ok ${r.v.area()}"; is Err -> "err ${r.m}" }
fun <T, R> Res<T>.map(f: (T) -> R): Res<R> = when (this) { is Ok -> Ok(f(v)); is Err -> this }
fun total(vararg bs: Box<Shape>): Int = bs.sumOf { take(it) }
fun withDefault(b: Box<Shape> = Box(Sq(7))): Int = take(b)
fun make(f: (Int) -> Box<Shape>): Int = take(f(3))
fun read(s: Source<Shape>): Int = s.next().area()
fun feed(s: Sink<Sq>): Int = s.put(Sq(4))

fun main() {
    println(take(Box(Sq(2)))); println(take(wrap(Sq(3)))); println(take(boxOf(1)) + take(boxOf(2))); println(pick(0) == null); println(pick(1)?.v?.area())
    val b: Box<Shape> = Box(Sq(4)); println(b.get().area())
    val nested: Box<Box<Shape>> = Box(Box(Sq(5))); println(nested.v.v.area())
    val xs: List<Box<Shape>> = listOf(Box(Sq(1)), Box(Circle(1))); println(xs.map { take(it) })
    val ys: List<Box<Shape>> = listOf(1, 2).map { Box(Sq(it)) }; println(ys.sumOf { take(it) })
    val m: Map<String, Box<Shape>> = mapOf("a" to Box(Sq(2))); println(m["a"]?.v?.area())
    val p: Pair<Box<Shape>, Int> = Pair(Box(Sq(3)), 1); println(take(p.first) + p.second)
    val e: Entry<Any, Shape> = Entry(1, Sq(6)); println("${e.key} ${e.value.area()}")
    val n: Box<Int?> = Box(1); println(n.v?.plus(1)); println(any(3).v); println(any(null).v)
    println(total(Box(Sq(1)), Box(Circle(2)))); println(withDefault()); println(make { Box(Sq(it)) }); println(make { x -> if (x > 5) return@make Box(Circle(x)); Box(Sq(x + 1)) })
    val shelf = Shelf(Box(Circle(1))); shelf.top = Box(Sq(8)); println(take(shelf.top) + take(shelf.all[0]))
    val out = mutableListOf<Box<Shape>>(); out.add(Box(Sq(2))); out += Box(Circle(2)); out[0] = Box(Sq(3)); println(out.map { take(it) })
    for (i in 0..2) println(show(load(i)) + " " + when (val a = load(i).map { it.area() }) { is Ok -> "area ${a.v}"; is Err -> a.m })
    val r: Res<Any> = Ok(5); println(if (r is Ok) r.v else "?")
    println(read(One(Sq(3)))); println(feed { it.s + 1 })
    val x: Box<Any> = Box("a"); val y = Box("a"); println(x == y); println(x === y); println(Entry("k", 1) == Entry<Any, Any>("k", 1))
}
