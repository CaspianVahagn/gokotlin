// P-348 (ADR-0055 phase 2): `Segment?` of a value class with several properties is `rt.Opt[Segment]` (the value and a present flag) where it is the whole
// type of a local, a parameter, a result or a property: a non-null result needs no box. Inside another type (`List<Segment?>`, `Pair<Segment?, Int>`, a type
// argument, a function type) it stays the box `*Segment`, converted at the boundary (`rt.OptBox(p)`, `o.Ptr()`); a property of the class's own type
// (`val next: Chain?`) keeps the box (a Go struct cannot contain itself).
value class Segment(val start: Int, val stop: Int, val padding: Int = 0) : Sized {
    fun len(): Int = stop - start + padding

    fun withStop(v: Int): Segment = Segment(start, v, padding)

    override fun size(): Int = len()
}

interface Sized {
    fun size(): Int
}

// `==` by the generated `Equals` (a Double field)
value class Point(val x: Double, val y: Double)

// a property of its own class keeps the box; a `Segment?` property is an Opt field
value class Chain(val v: Int, val next: Chain?, val seg: Segment?) {
    fun sum(): Int = v + (next?.sum() ?: 0) + (seg?.len() ?: 0)
}

class Holder(var seg: Segment?) {
    var last: Segment? = null

    fun swap(s: Segment?): Segment? {
        val old = seg
        seg = s
        last = old
        return old
    }
}

data class Tok(val name: String, val seg: Segment?)

interface Finder {
    fun find(k: Int): Segment?
}

class ListFinder(private val xs: List<Segment>) : Finder {
    override fun find(k: Int): Segment? {
        for (s in xs) if (s.start == k) return s
        return null
    }
}

// a type parameter instantiated by `Segment?`: the Go method keeps the box of the generic interface
interface Source<T> {
    fun get(): T
}

class SegSource(private val s: Segment?) : Source<Segment?> {
    override fun get(): Segment? = s
}

var cached: Segment? = null

fun find(xs: List<Segment>, start: Int): Segment? {
    for (s in xs) if (s.start == start) return s
    return null
}

fun describe(s: Segment?): String = if (s == null) "none" else "len " + s.len()

fun Segment?.orEmpty(): Segment = this ?: Segment(0, 0)

fun lenOrZero(s: Segment? = null): Int = s?.len() ?: 0

fun whenOf(s: Segment?): String = when (s) {
    null -> "null"
    Segment(1, 4) -> "first"
    else -> "other " + s.stop
}

fun firstOrNone(xs: List<Segment?>): Segment? = xs[0]

fun <T> optOf(t: T?): String = if (t == null) "null" else "some " + t

fun <T> same(t: T): T = t

fun <T : Any> orElse(t: T?, d: T): T = t ?: d

fun pick(b: Boolean, s: Segment): Segment? = if (b) s else null

inline fun pickInline(b: Boolean, s: Segment): Segment? = if (b) s else null

fun guard(s: Segment?): Int {
    if (s == null) return -1
    return s.len()
}

fun safe(xs: List<Segment>, k: Int): Segment? = try {
    find(xs, k) ?: throw IllegalStateException("no $k")
} catch (e: IllegalStateException) {
    null
}

fun apply(s: Segment?, f: (Segment?) -> Int): Int = f(s)

fun make(f: () -> Segment?): Segment? = f()

fun main() {
    val list = listOf(Segment(1, 4), Segment(5, 8, 1))
    val hit = find(list, 5)
    val miss = find(list, 42)

    // the operations of a nullable value
    println(hit?.len())
    println(miss?.len())
    println(miss?.len() ?: -1)
    if (hit != null) println(hit.padding)
    println(hit == Segment(5, 8, 1))
    println(hit == miss)
    println(miss == null)
    println(hit != null)
    println(hit)
    println(miss)
    println("hit $hit miss $miss")
    println("" + hit?.toString() + " " + miss?.toString())
    val orDefault = miss ?: Segment(0, 1)
    println(orDefault.len())
    println(hit?.let { it.len() * 2 })
    println(miss?.let { it.len() * 2 } ?: "none")
    println(hit?.withStop(20)?.len())
    println(describe(hit) + " " + describe(miss) + " " + describe(null) + " " + describe(Segment(2, 3)))
    println(miss.orEmpty().len())
    println(lenOrZero() + lenOrZero(hit))
    println(whenOf(null) + " " + whenOf(Segment(1, 4)) + " " + whenOf(hit))
    println(guard(hit) + guard(miss))
    println(pick(true, Segment(1, 2))?.len())
    println(pickInline(false, Segment(1, 2))?.len())
    println(safe(list, 1)?.stop)
    println(safe(list, 2)?.stop)
    val sure: Segment? = pick(true, Segment(6, 9))
    println(sure!!.stop)
    try {
        println(miss!!.stop)
    } catch (e: NullPointerException) {
        println("npe")
    }

    // a var: assigned null, a value, another Opt
    var cur: Segment? = null
    for (s in list) if (s.padding == 1) cur = s
    println(cur)
    cur = miss
    println(cur == null)
    cur = hit
    val counter = { cur?.len() ?: 0 }
    println(counter())
    cur = null
    println(counter())

    // properties: a class field, a top-level var, a data class, a value class field
    val h = Holder(hit)
    println(h.swap(null))
    println(h.seg == null)
    println(h.last?.stop)
    h.seg = Segment(3, 9)
    println(h.seg)
    cached = h.seg
    println(cached?.len())
    cached = null
    println(cached)
    val tok = Tok("t", hit)
    println(tok)
    println(tok == Tok("t", Segment(5, 8, 1)))
    println(tok.copy(seg = null))
    println(tok.hashCode() == Tok("t", Segment(5, 8, 1)).hashCode())
    val chain = Chain(1, Chain(2, null, Segment(0, 5)), hit)
    println(chain.sum())
    println(chain.next?.seg)
    println(chain.seg?.stop)
    println(chain)

    // members: an interface with a `Segment?` result, a generic interface instantiated by `Segment?`
    val finder: Finder = ListFinder(list)
    println(finder.find(1)?.len())
    println(finder.find(9))
    val src: Source<Segment?> = SegSource(hit)
    println(src.get()?.stop)
    println(SegSource(null).get())

    // inside other types: the box
    val boxes: List<Segment?> = listOf(hit, miss, Segment(7, 7))
    println(boxes)
    println(boxes.filterNotNull().size)
    val firstBox = boxes[0]
    println(firstBox?.len())
    println(firstOrNone(boxes))
    val more = mutableListOf<Segment?>()
    more.add(hit)
    more.add(null)
    more.add(cur)
    println(more)
    println(boxes.contains(miss))
    val byName: Map<String, Segment?> = mapOf("hit" to hit, "miss" to miss)
    println(byName["hit"]?.len())
    println(byName["nope"])
    val plain = mapOf("a" to Segment(1, 2))
    val looked = plain["a"]
    println(looked?.stop)
    println(plain["b"] == null)
    val pair = Pair(hit, 1)
    println(pair.first?.stop)
    val back: Segment? = pair.first
    println(back)

    // generics: `T?` (an rt.Opt[T] of its own) and a `T` instantiated by `Segment?`
    println(optOf(hit) + " " + optOf(miss))
    println(same(hit)?.len())
    println(same(miss))
    println(orElse(miss, Segment(4, 4)).len())
    println(orElse(hit, Segment(4, 4)).len())

    // function types: a lambda over the box
    println(apply(hit) { it?.len() ?: -1 })
    println(apply(miss) { it?.len() ?: -1 })
    println(make { hit }?.stop)
    println(make { null })
    val ref: (List<Segment>, Int) -> Segment? = ::find
    println(ref(list, 1)?.stop)

    // Any? and an interface: the value or null
    val any: Any? = hit
    println(any is Segment)
    val anyMiss: Any? = miss
    println(anyMiss == null)
    println((any as? Segment)?.stop)
    val again = any as Segment?
    println(again?.len())
    val noneBack = anyMiss as Segment?
    println(noneBack)
    val sized: Sized? = hit
    println(sized?.size())
    val sizedMiss: Sized? = miss
    println(sizedMiss == null)

    // a `Segment?` with a Double field: `==` by Equals
    val p1: Point? = Point(0.0, 1.0)
    val p2: Point? = null
    println(p1 == Point(0.0, 1.0))
    println(p1 == p2)
    println(p2 == null)
}
