// P-347 (ADR-0055, MK-04): a value class with several properties is a Go struct value: fields named as in a final class, value receivers,
// `NewSegment(...) Segment`, `[]Segment` for its lists, and `Segment?` the box `*Segment`
value class Segment(val start: Int, val stop: Int, val padding: Int = 0) {
    fun len(): Int = stop - start + padding

    fun withStop(v: Int): Segment = Segment(start, v, padding)

    fun isEmpty(): Boolean = start == stop
}

// `init` with `require` runs on the value; a property with a getter only is a method
value class Range(val from: Int, val to: Int) {
    init {
        require(from <= to) { "from $from > to $to" }
    }

    val size: Int get() = to - from
}

interface Sized {
    fun size(): Int
}

interface Named {
    val name: String
}

// implements an interface (a method and a property: the property that implements `name` is a method, as in a final class)
value class Label(override val name: String, val weight: Int) : Sized, Named {
    override fun size(): Int = name.length + weight
}

// `==` of a Double field is Kotlin's `equals` (NaN equals NaN, 0.0 is not -0.0): the generated `Equals`, never Go's `==`
value class Point(val x: Double, val y: Double)

// a nested value class field compares with Go `==` when every field does
value class Span(val seg: Segment, val tag: Char)

// a field that is a class or a list: `==` is `Equals` (Go's `==` would compare the pointer, or not compile)
class Box(val v: Int)

value class Holder(val box: Box, val items: List<Int>)

// a nullable property of the class's own type is a pointer field
value class Chain(val v: Int, val next: Chain?) {
    fun sum(): Int = v + (next?.sum() ?: 0)
}

// its own equals / hashCode: `==` and the keys use them
value class Loose(val a: Int, val note: String) {
    override fun equals(other: Any?): Boolean = other is Loose && other.a == a

    override fun hashCode(): Int = a
}

// a private property is an unexported field
value class Secret(private val code: Int, val hint: String) {
    fun check(c: Int): Boolean = c == code
}

fun total(xs: List<Segment>): Int {
    var n = 0
    for (s in xs) n += s.len()
    return n
}

fun <T> firstOf(xs: List<T>): T = xs[0]

fun sizeOf(s: Sized): Int = s.size()

fun find(xs: List<Segment>, start: Int): Segment? {
    for (s in xs) if (s.start == start) return s
    return null
}

fun main() {
    val a = Segment(1, 4)
    val b = Segment(1, 4, 0)
    println(a.len())
    println(a.withStop(9).len())
    println(a == b)
    println(a != Segment(2, 4))
    println(a)
    println("seg $a has ${a.len()}")
    println(a.hashCode() == b.hashCode())

    // collections hold the values
    val list = listOf(a, Segment(5, 8, 1))
    println(total(list))
    val more = mutableListOf<Segment>()
    more.add(a)
    more.add(Segment(0, 0))
    println(more.count { it.isEmpty() })
    val arr = arrayOf(a, b)
    println(arr.size)
    println(arr[1].stop)
    val byName = mapOf("a" to a, "z" to Segment(9, 9))
    println(byName["z"]?.isEmpty())
    println(firstOf(list).stop)
    println(list.map { it.start })

    // map keys and set elements: a Go key when Go's `==` is `equals`, else hashed
    val bySeg = mapOf(a to "a", Segment(2, 3) to "b")
    println(bySeg[Segment(1, 4)])
    println(setOf(a, b, Segment(2, 3)).size)
    val byPoint = mapOf(Point(0.0, 1.0) to "p")
    println(byPoint[Point(0.0, 1.0)])
    println(byPoint[Point(-0.0, 1.0)])

    // Double fields: equals, not IEEE
    val zero = 0.0
    val nan = zero / zero
    println(Point(nan, 1.0) == Point(nan, 1.0))
    println(Point(0.0, 1.0) == Point(-0.0, 1.0))
    println(Point(1.5, 2.0))

    val s1 = Span(a, 'x')
    println(s1 == Span(Segment(1, 4), 'x'))
    println(s1.seg.len())
    println(s1)

    val box = Box(1)
    println(Holder(box, listOf(1, 2)) == Holder(box, listOf(1, 2)))
    println(Holder(box, listOf(1)) == Holder(Box(1), listOf(1)))

    val chain = Chain(1, Chain(2, Chain(3, null)))
    println(chain.sum())
    println(chain.next?.v)
    println(chain == Chain(1, Chain(2, Chain(3, null))))

    println(Loose(1, "x") == Loose(1, "y"))
    println(setOf(Loose(1, "x"), Loose(1, "y")).size)

    println(Secret(7, "lucky").check(7))
    println(Secret(7, "lucky").hint)

    // the interfaces it implements
    val l = Label("ab", 3)
    println(sizeOf(l))
    val n: Named = l
    println(n.name)
    println(l.name)

    // init + require
    println(Range(1, 3).size)
    try {
        Range(3, 1)
    } catch (e: IllegalArgumentException) {
        println(e.message)
    }

    // is / as from Any
    val any: Any = a
    println(any is Segment)
    println(any is Range)
    println((any as? Range)?.size)
    println((any as? Segment)?.stop)
    val back = any as Segment
    println(back.stop)
    println(any)
    val anyEq: Any = Segment(1, 4)
    println(any == anyEq)

    // Segment? is the box *Segment
    val hit = find(list, 5)
    val miss = find(list, 42)
    println(hit?.len())
    println(miss?.len())
    println(miss?.len() ?: -1)
    if (hit != null) println(hit.padding)
    println(hit!!.stop)
    println(hit == Segment(5, 8, 1))
    println(miss == null)
    println(hit)
    val orDefault = miss ?: Segment(0, 1)
    println(orDefault.len())
}
