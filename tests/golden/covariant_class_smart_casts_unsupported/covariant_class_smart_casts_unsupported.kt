// P-781: the smart cast after an assignment where the use needs the narrower type argument itself: the object in the variable is a `Bag<Shape>` in Go (ways out: golden covariant_class_way_out)
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
class Circle(val r: Int) : Shape { override fun area(): Int = 3 * r * r }
class Bag<out T>(val items: List<T>)
class Box<out T>(val v: T) { fun <R> map(f: (T) -> R): Box<R> = Box(f(v)) }

fun main() {
    var bag: Bag<Shape> = Bag(listOf(Circle(1)))
    bag = Bag(listOf(Sq(4)))
    println(bag.items.map { it.s })
    for (x in bag.items) println(x.s)
    val items = bag.items
    println(items.size)
    var b: Box<Shape> = Box(Circle(1))
    b = Box(Sq(4))
    println(b.let { it.v.s }); println(b.map { it.s }.v)
}
