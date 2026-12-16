// P-348 (ADR-0055 phase 2), next to value_class_multi_field_nullable: `Segment?` as `rt.Opt[Segment]` through declarations of every kind: an open class
// and its override, an interface property and its default method, a generic class (whose `T` keeps the box, whose `T?` is its own `rt.Opt[T]`), an
// anonymous object that captures an Opt, a companion and an object property, an extension property, a secondary constructor, defaults, destructuring,
// `@Throws`, bound and unbound references to members, an operator `get`, a local function (the box), and value classes that keep the box: one with a
// single property (Q812) and one whose property is its own type.
value class Segment(val start: Int, val stop: Int) {
    fun len(): Int = stop - start
}

interface HasSeg {
    val seg: Segment?

    fun describe(prefix: Segment?): String = "" + prefix?.len() + "/" + seg?.len()
}

open class Base(override val seg: Segment?) : HasSeg {
    open fun pick(other: Segment?): Segment? = other ?: seg

    var note: Segment? = null
}

class Derived(seg: Segment?) : Base(seg) {
    override fun pick(other: Segment?): Segment? = if (other == null) null else Segment(other.start, other.stop + 1)

    constructor(start: Int) : this(if (start < 0) null else Segment(start, start + 2))
}

class Box<T>(val v: T)

class Cell<T>(var v: T?) {
    fun get(): T? = v
}

fun <T> firstOrNone(xs: List<T>): T? = if (xs.isEmpty()) null else xs[0]

class Cfg(val seg: Segment? = null, val n: Int = 1)

data class Tok(val name: String, val seg: Segment?)

object Registry {
    var last: Segment? = null
}

class Shared {
    companion object {
        var seg: Segment? = null
    }
}

val Segment?.isSet: Boolean get() = this != null

value class Wrap(val s: Segment?)

@Throws(IllegalStateException::class)
fun parse(k: Int): Segment? = if (k < 0) throw IllegalStateException("negative") else if (k == 0) null else Segment(0, k)

fun count(vararg xs: Segment?): Int = xs.count { it != null }

fun firstStop(xs: List<Segment>, k: Int): Int {
    val s = xs.firstOrNull { it.start == k } ?: return -1
    return s.stop
}

class Table(private val xs: List<Segment>) {
    operator fun get(i: Int): Segment? = if (i < xs.size) xs[i] else null
    val first: Segment? get() = this[0]
    infix fun or(d: Segment): Segment = this[5] ?: d
}

fun Segment?.orEmpty(): Segment = this ?: Segment(0, 0)

fun three(a: Segment?, b: Segment?, c: Segment?): Segment? = a ?: b ?: c

fun localUse(n: Int): Int {
    fun inner(s: Segment?): Int = s?.len() ?: n
    return inner(null) + inner(Segment(0, 3))
}

class Gen<T>(val t: T) {
    fun opt(): T? = t
}

abstract class Shape {
    abstract fun bounds(): Segment?
}

class Line : Shape() {
    override fun bounds(): Segment? = Segment(0, 10)
}

value class Node(val v: Int, val next: Node?)

interface Sized {
    fun size(): Int
}

fun main() {
    val hit: Segment? = Segment(1, 4)
    val miss: Segment? = null

    // an open class and its override, an interface property and default method
    val b = Base(hit)
    val d = Derived(miss)
    println(b.pick(null)?.len())
    println(d.pick(hit)?.stop)
    println(d.pick(null))
    val hs: HasSeg = b
    println(hs.seg)
    println(hs.describe(Segment(0, 9)))
    println(d.describe(null))
    println(Derived(-1).seg == null)
    println(Derived(3).seg)
    b.note = hit
    println(b.note?.stop)
    val bases: List<Base> = listOf(b, d)
    for (x in bases) println(x.pick(Segment(2, 3)))

    // a generic class: `T` instantiated by `Segment?` is the box, `T?` of `Cell<Segment>` its own Opt
    val box = Box(hit)
    val fromBox: Segment? = box.v
    println(fromBox?.len())
    val cell = Cell<Segment>(null)
    println(cell.get())
    cell.v = hit
    println(cell.get()?.stop)
    println(cell.v)
    println(firstOrNone(listOf(Segment(5, 6)))?.len())
    println(firstOrNone(emptyList<Segment>()))

    // an anonymous object that captures an Opt (a `val` and a `var`)
    var cur: Segment? = hit
    val sized = object : Sized {
        override fun size(): Int = (cur?.len() ?: 0) + (hit?.len() ?: 0)
    }
    println(sized.size())
    cur = null
    println(sized.size())
    val setter = { s: Segment? -> cur = s }
    setter(Segment(0, 7))
    println(cur?.len())

    // defaults, a data class, destructuring, an object and a companion property, an extension property
    println(Cfg().seg)
    println(Cfg(Segment(1, 2)).seg?.len())
    val tok = Tok("a", hit)
    val (name, sg) = tok
    println(name + " " + sg)
    println(tok.component2()?.stop)
    Registry.last = hit
    println(Registry.last)
    Shared.seg = Segment(3, 3)
    println(Shared.seg?.len())
    println(hit.isSet.toString() + " " + miss.isSet)

    // `!!` of a call, `null ==`, `when` with `null` and `else`, an elvis with `return`, an expression `when`
    println(parse(3)!!.stop)
    println(null == miss)
    for (x in listOf(hit, miss)) {
        val w = when (x) {
            null -> "none"
            else -> "seg " + x.len()
        }
        println(w)
    }
    println(firstStop(listOf(Segment(1, 2), Segment(3, 8)), 3))
    println(firstStop(listOf(Segment(1, 2)), 3))
    val k = 2
    val chosen: Segment? = when (k) {
        1 -> hit
        2 -> Segment(9, 12)
        else -> null
    }
    println(chosen)
    println("stop ${hit?.stop} of $hit")
    println(hit?.takeIf { it.len() > 2 })
    println(hit?.takeIf { it.len() > 5 })
    println(listOf(1, 2, 3).mapNotNull { if (it == 2) null else Segment(it, it * 2) })

    // `@Throws`, a vararg of boxes
    println(parse(0))
    try {
        parse(-1)
    } catch (e: IllegalStateException) {
        println(e.message)
    }
    println(count(hit, miss, Segment(0, 1)))

    // references to members: bound, as a function type of boxes
    val pickRef: (Segment?) -> Segment? = d::pick
    println(pickRef(Segment(4, 5)))
    println(pickRef(null))
    val unbound: (Base, Segment?) -> Segment? = Base::pick
    println(unbound(b, null))
    println(unbound(d, Segment(1, 1)))

    // a value class of one property keeps the box `*Segment`
    val w = Wrap(hit)
    println(w.s?.len())
    println(Wrap(null).s)

    // an operator `get`, an infix member, an elvis chain, a local function (a Go func value: the box), a generic `T?` result, an abstract member, a value class
    // whose property is its own type (the box, also in its constructor), an array of boxes, a loop that reassigns an Opt, a smart cast in `&&`
    val mk: (String, Segment?) -> Tok = { a, b -> Tok(a, b) }
    println(mk("x", Segment(1, 2)))
    println(mk("y", null))
    val ext: (Segment?) -> Segment = Segment?::orEmpty
    println(ext(null))
    val prop: (Tok) -> Segment? = { it.seg }
    println(prop(Tok("z", Segment(3, 4))))
    val t = Table(listOf(Segment(1, 2)))
    println(t[0])
    println(t[1])
    println(t.first?.len())
    println(t or Segment(9, 9))
    println(three(null, null, Segment(7, 8)))
    println(three(null, null, null))
    println(localUse(5))
    val g = Gen(Segment(2, 4))
    println(g.opt()?.len())
    val gn = Gen<Segment?>(null)
    println(gn.opt())
    val shapes: List<Shape> = listOf(Line())
    println(shapes[0].bounds())
    val r = t[0]?.let { it.len() + 1 } ?: run { -1 }
    println(r)
    val n = Node(1, Node(2, null))
    println(n.next?.v)
    println(n.next?.next)
    var acc: Segment? = null
    for (i in 0..2) {
        acc = if (acc == null) Segment(i, i) else Segment(acc.start, i)
    }
    println(acc)
    val arr = arrayOfNulls<Segment>(2)
    arr[0] = Segment(1, 1)
    println(arr[0])
    println(arr[1])
    val q: Segment? = arr[0]
    println(q?.stop)
    val s2: Segment? = t[0]
    if (s2 != null && s2.len() > 0) println("pos " + s2.len())
    println(s2?.hashCode() == Segment(1, 2).hashCode())
    println(s2 != Segment(1, 2))
    println(s2 != null)
}
