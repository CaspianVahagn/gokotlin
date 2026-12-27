// P-781: after `b = Box(Sq(3))` Kotlin reads a `var b: Box<Shape>` as a `Box<Sq>`; the object is a `Box<Shape>` in Go, and what is read from it is the `Sq`
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
class Circle(val r: Int) : Shape { override fun area(): Int = 3 * r * r }
class Box<out T>(val v: T) { fun get(): T = v; fun self(): Box<T> = this }
class Bag<out T>(val items: List<T>)
sealed class Res<out T>
class Ok<T>(val v: T) : Res<T>()
class Err(val m: String) : Res<Nothing>()
fun take(b: Box<Shape>): Int = b.v.area()
fun <T> Box<T>.second(): T = v
fun <T> hold(b: Box<T>, other: T, first: Boolean): T = if (first) b.v else other
fun <T> show(r: Res<T>): String = when (r) { is Ok -> "ok"; is Err -> "err ${r.m}" }
fun message(r: Res<Shape>): String { if (r !is Err) return "ok"; return r.m }
fun either(r: Res<Shape>): Int { if (r is Err) return r.m.length; r as Ok; return r.v.area() }
fun largest(n: Int): Int { var best: Box<Shape>? = null; for (i in 1..n) if (best == null || best.v.area() < 5) best = Box(Sq(i)); return best?.v?.area() ?: 0 }

fun main() {
    var b: Box<Shape> = Box(Circle(1))
    println(b.v.area())
    b = Box(Sq(3))
    println(b.v.s); println(b.get().s + 1); println(b.self().v.s); println(b.second().s); println(hold(b, Sq(1), true).s); println(take(b))
    val c = b
    println(c.v.s)
    var n: Box<Any> = Box("x"); println(n.v)
    n = Box(3); println(n.v + 1)
    var bag: Bag<Shape> = Bag(listOf(Circle(1))); println(bag.items.size)
    bag = Bag(listOf(Sq(4))); println(bag.items.size); println(bag.items[0].s)
    var r: Res<Shape> = Err("none"); println(show(r))
    r = Ok(Sq(5)); println(r.v.s); println(show(r))
    println(message(r)); println(either(r)); println(either(Err("four"))); println(message(Err("m")))
    val e: Res<Shape> = Err("cast"); println((e as Err).m); println(e.m); println((e as? Err)?.m)
    println(largest(4))
}
