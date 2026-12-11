// P-201: the adapter of a function type converts a collection result (covariant) or parameter (contravariant) whose Go type differs: a `MutableList` as a `List` is
// the slice it points to, a list as an `Iterable` is `rt.SliceIterable` (also of a wider element type), a `MutableList` the view `rt.PtrIterable` (P-215), nil stays nil
interface Shape {
    fun area(): Int
}

class Sq(val s: Int) : Shape {
    override fun area(): Int = s * s
}

fun ml(f: () -> MutableList<Int>): () -> List<Int> = f
fun its(f: () -> List<Sq>): () -> Iterable<Shape> = f
fun sameIts(f: () -> List<Int>): () -> Iterable<Int> = f
fun mutableIts(f: () -> MutableList<Sq>): () -> Iterable<Shape> = f
fun mlWiden(f: () -> MutableList<Sq>): () -> List<Shape> = f
fun mlBoxes(f: () -> MutableList<Double>): () -> Collection<Double?> = f
fun nullableMl(f: () -> MutableList<Int>?): () -> List<Int>? = f
fun nullableIts(f: () -> List<Sq>?): () -> Iterable<Shape>? = f
fun nullableMutableIts(f: () -> MutableList<Int>?): () -> Iterable<Int>? = f
fun param(f: (List<Int>) -> Int): (MutableList<Int>) -> Int = f
fun paramIts(f: (Iterable<Shape>) -> Int): (List<Sq>) -> Int = f
fun nested(f: () -> () -> MutableList<Int>): () -> () -> List<Int> = f

fun total(xs: Iterable<Shape>?): Int {
    if (xs == null) return -1
    var t = 0
    for (x in xs) t += x.area()
    return t
}

fun ints(xs: Iterable<Int>?): String {
    if (xs == null) return "null"
    var s = ""
    for (x in xs) s += "$x;"
    return s
}

fun main() {
    val backing = mutableListOf(1, 2)
    backing.add(3)
    println(ml { backing }())
    println(ints(sameIts { listOf(4, 5) }()))
    println(total(its { listOf(Sq(2), Sq(3)) }()))
    val squares = mutableListOf(Sq(1))
    squares.add(Sq(4))
    println(total(mutableIts { squares }()))
    println(mlWiden { squares }().sumOf { it.area() })
    val doubles = mutableListOf(1.5)
    doubles.add(2.5)
    println(mlBoxes { doubles }())

    // nullable results: null stays null, a list stays the list
    var absent: MutableList<Int>? = null
    println(nullableMl { absent }())
    absent = mutableListOf(7)
    println(nullableMl { absent }())
    println(total(nullableIts { null }()))
    println(total(nullableIts { listOf(Sq(5)) }()))
    val gone: MutableList<Int>? = if (backing.size > 10) backing else null
    println(nullableMutableIts { gone }() == null)
    println(ints(nullableMutableIts { backing }()))

    // parameters: the adapter converts the argument it is called with
    val size = param { it.size }
    println(size(backing))
    val area = paramIts { xs -> total(xs) }
    println(area(listOf(Sq(2), Sq(2))))
    println(area(emptyList()))

    // a function result that is itself a function with a collection result
    println(nested { { backing } }()())

    // single values: a nullable MutableList as a nullable Iterable is the view rt.PtrIterable (P-215), nil for null
    val noList: MutableList<Int>? = if (backing.size > 10) backing else null
    val noIterable: Iterable<Int>? = noList
    println(noIterable == null)
    val someList: MutableList<Int>? = if (backing.size > 1) backing else null
    val someIterable: Iterable<Int>? = someList
    println(ints(someIterable))

    // a set of a wider element type is a copy into a set of the target type, `map<Sq, Shape> { it }.toSet()` (the P-201 diagnostic of `Set<Sq>` as `Set<Shape>` says so)
    val sqs = setOf(Sq(3), Sq(4))
    val shapes: Set<Shape> = sqs.map<Sq, Shape> { it }.toSet()
    println(shapes.size)
    println(shapes.sumOf { it.area() })

    // each call of the adapter calls the function again
    var calls = 0
    val counted = ml {
        calls++
        mutableListOf(calls)
    }
    println(counted())
    println(counted())
    println(calls)
}
