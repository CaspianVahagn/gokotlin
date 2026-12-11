// P-210: a value of the stdlib type Iterable<Sq> (or Iterable<T> with T : Shape) where an Iterable<Shape> is expected: Go's rt.Iterable[*Sq] is no
// rt.Iterable[Shape], so it is the view rt.WidenIterable (each element widened as it is read, nil for nil, equals / toString of the source), as a class of
// the program that implements Iterable<Sq> is since P-208: a single value, a function result and parameter, a tuple component, a type parameter
interface Shape {
    fun area(): Int
}

class Sq(val side: Int) : Shape {
    override fun area(): Int = side * side
    override fun toString(): String = "Sq($side)"
}

class ListIt<T>(private val items: List<T>) : Iterator<T> {
    private var at = 0
    override fun hasNext(): Boolean = at < items.size
    override fun next(): T = items[at++]
}

class Bag(private val items: MutableList<Sq>) : Iterable<Sq> {
    override fun iterator(): Iterator<Sq> = ListIt(items)
    fun add(s: Sq) { items.add(s) }
}

fun total(shapes: Iterable<Shape>): Int {
    var sum = 0
    for (s in shapes) sum += s.area()
    return sum
}

fun f(xs: Iterable<Sq>): Iterable<Shape> = xs
fun nullable(xs: Iterable<Sq>?): Iterable<Shape>? = xs
fun later(g: () -> Iterable<Sq>): () -> Iterable<Shape> = g
fun laterNullable(g: () -> Iterable<Sq>?): () -> Iterable<Shape>? = g
fun consumer(g: (Iterable<Shape>) -> Int): (Iterable<Sq>) -> Int = g
fun <T : Shape> ofT(xs: Iterable<T>): Iterable<Shape> = xs
fun <T : Shape> ofTLater(g: () -> Iterable<T>): () -> Iterable<Shape> = g
fun <T : Any> anys(xs: Iterable<T>): Iterable<Any> = xs
fun ints(xs: Iterable<Int>): Iterable<Any> = xs
fun boxes(xs: Iterable<Int>): Iterable<Int?> = xs
fun pair(xs: Iterable<Sq>): Pair<Iterable<Shape>, Int> = Pair(xs, 1)
fun widenPair(p: Pair<Iterable<Sq>, Int>): Pair<Iterable<Shape>, Int> = p

fun main() {
    val sqs: Iterable<Sq> = listOf(Sq(1), Sq(2))
    println(total(f(sqs)))
    println(total(sqs))
    println(total(later { sqs }()))
    println(nullable(null) == null)
    println(nullable(sqs)?.let { total(it) })
    println(laterNullable { null }() == null)
    println(laterNullable { sqs }()?.let { total(it) })
    println(consumer { total(it) }(sqs))
    println(total(ofT(listOf(Sq(3)))))
    println(total(ofTLater { listOf(Sq(4)) }()))
    for (x in anys(listOf("a", 1))) println(x)
    for (x in ints(listOf(5))) println(x is Int)
    for (x in boxes(listOf(6))) println(x)
    println(total(pair(sqs).first))
    println(total(widenPair(Pair(sqs, 2)).first))
    // a view: a class behind the Iterable is asked for a new iterator each time
    val bag = Bag(mutableListOf(Sq(1)))
    val asSq: Iterable<Sq> = bag
    val shapes = f(asSq)
    bag.add(Sq(2))
    println(total(shapes))
    println(shapes is Bag)
    val seen: Any = f(sqs)
    println(seen)
    println(f(sqs) == sqs)
    val local: Iterable<Shape> = sqs
    println(total(local))
    val chosen: Iterable<Shape> = if (total(sqs) > 1) sqs else listOf()
    println(total(chosen))
    val make: () -> Iterable<Shape> = { sqs }
    println(total(make()))
    var v: Iterable<Shape> = sqs
    println(total(v))
    v = bag
    println(total(v))
}
