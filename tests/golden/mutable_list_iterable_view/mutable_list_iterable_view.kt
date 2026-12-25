// P-215: a MutableList given where an Iterable is expected is a view of the list (rt.PtrIterable over its *[]T), as Kotlin's Iterable is the list object itself:
// an element added later is seen, also through a widened view, a nullable one, a function-type adapter and a tuple component. A List keeps rt.SliceIterable.
interface Shape {
    fun area(): Int
}

class Sq(val s: Int) : Shape {
    override fun area(): Int = s * s
    override fun toString(): String = "Sq($s)"
}

class Holder {
    val items = mutableListOf(10)
}

fun total(xs: Iterable<Int>): Int {
    var sum = 0
    for (x in xs) sum += x
    return sum
}

fun areas(xs: Iterable<Shape>): Int {
    var sum = 0
    for (x in xs) sum += x.area()
    return sum
}

var kept: Iterable<Int>? = null

fun keep(xs: Iterable<Int>) {
    kept = xs
}

fun asIterable(xs: MutableList<Int>): Iterable<Int> = xs

fun results(f: () -> MutableList<Sq>): () -> Iterable<Shape> = f

fun same(f: () -> MutableList<Int>): () -> Iterable<Int> = f

fun maybeResults(f: () -> MutableList<Int>?): () -> Iterable<Int>? = f

fun params(f: (Iterable<Int>) -> Int): (MutableList<Int>) -> Int = f

fun <T : Shape> shapesOf(xs: MutableList<T>): Iterable<Shape> = xs

fun <T> itemsOf(xs: MutableList<T>): Iterable<T> = xs

fun main() {
    // the ticket's form
    val ml = mutableListOf(1, 2, 3)
    val asIt: Iterable<Int> = ml
    ml.add(4)
    println(asIt.count())
    println(asIt.toList())
    println(asIt)
    println("as text: $asIt")
    println(asIt == ml)
    println(ml == asIt)
    println(asIt.hashCode() == ml.hashCode())
    // set, remove and clear are seen too; iterating twice starts over
    ml[0] = 9
    ml.removeAt(1)
    println(total(asIt))
    println(total(asIt))
    ml.clear()
    println(asIt.count())
    println(asIt.any())
    ml.add(7)
    println(asIt)

    // a later add while an iterator walks the list: the walk ends at the length it began with, so that a loop that appends ends (JVM: hasNext is true, next throws)
    val growing = mutableListOf(1)
    val view: Iterable<Int> = growing
    val it = view.iterator()
    println(it.next())
    growing.add(2)
    println(it.hasNext())

    // an argument kept by the callee
    val args = mutableListOf(1)
    keep(args)
    args.add(2)
    println(kept)
    println(total(args))

    // a function result, a property and a list element
    val fromFun = asIterable(args)
    args.add(3)
    println(fromFun)
    val h = Holder()
    val items: Iterable<Int> = h.items
    h.items.add(11)
    println(items)
    val rows = listOf(mutableListOf(1), mutableListOf(2))
    val row: Iterable<Int> = rows[1]
    rows[1].add(3)
    println(row)

    // the variable gets another list: the view stays on the old one, as Kotlin's reference does
    var swapped = mutableListOf(1)
    val old: Iterable<Int> = swapped
    swapped = mutableListOf(5)
    swapped.add(6)
    println(old)
    println(swapped)

    // widened elements: Sq as Shape, Int as Int? and as Any
    val sqs = mutableListOf(Sq(1))
    val shapes: Iterable<Shape> = sqs
    sqs.add(Sq(2))
    println(shapes)
    println(areas(shapes))
    println(areas(sqs))
    println(shapes == sqs)
    val boxes: Iterable<Int?> = ml
    val anys: Iterable<Any> = ml
    ml.add(8)
    println(boxes)
    println(anys)
    var boxTotal = 0
    for (b in boxes) if (b != null) boxTotal += b
    println(boxTotal)

    // nullable: null stays null, a list is the view
    val none: MutableList<Int>? = if (ml.size > 10) ml else null
    val noneIt: Iterable<Int>? = none
    println(noneIt)
    println(noneIt == null)
    val some: MutableList<Int>? = if (ml.size > 1) ml else null
    val someIt: Iterable<Int>? = some
    val someShapes: Iterable<Shape>? = if (sqs.size > 1) sqs else null
    ml.add(9)
    sqs.add(Sq(3))
    println(someIt)
    println(someIt?.count())
    println(someShapes)

    // function-type adapters: result, widened result, nullable result, parameter
    val g = results { sqs }
    val shapesNow = g()
    sqs.add(Sq(4))
    println(shapesNow)
    val sameIt = same { ml }()
    ml.add(10)
    println(sameIt.count())
    val maybe = maybeResults { if (ml.isEmpty()) null else ml }()
    val nothing = maybeResults { null }()
    ml.add(11)
    println(maybe?.count())
    println(nothing)
    val sumAll = params { xs -> total(xs) }
    println(sumAll(mutableListOf(1, 2, 3)))

    // a tuple component
    val pair = Pair<Iterable<Int>, String>(ml, "ml")
    ml.add(12)
    println(pair.first.count())

    // a nullable MutableList of other elements, null and not null
    val maybeSqs: MutableList<Sq>? = if (sqs.isEmpty()) null else sqs
    val maybeShapes: Iterable<Shape>? = maybeSqs
    val noSqs: MutableList<Sq>? = if (sqs.isEmpty()) sqs else null
    val noShapes: Iterable<Shape>? = noSqs
    sqs.add(Sq(5))
    println(maybeShapes)
    println(noShapes)

    // type parameters: a MutableList<T> as an Iterable<Shape> and as an Iterable<T>
    val viaT = shapesOf(sqs)
    val viaItems = itemsOf(ml)
    sqs.add(Sq(6))
    ml.add(13)
    println(areas(viaT))
    println(viaItems.count())

    // fresh lists have no other holder; a List keeps rt.SliceIterable
    val fresh: Iterable<Int> = mutableListOf(4, 5)
    println(fresh)
    val ro: List<Int> = listOf(1, 2)
    val roIt: Iterable<Int> = ro
    println(roIt)

    // a private list read as an Iterable in a loop stays its own slice
    val local = mutableListOf(3)
    local.add(4)
    for (x in local) print(x)
    println()
}
