// P-644: references to members of a value class: adapted ones, inherited ones, private ones, on nullable and smart-cast receivers, as a SAM.
interface Shape {
    fun area(): Double
    fun twice(k: Double): Double = area() * k
}

value class V(val x: Double, val y: Double) : Shape, Comparable<V> {
    infix fun dot(o: V) = x * o.x + y * o.y
    override fun area() = x * y
    override fun compareTo(other: V): Int = x.compareTo(other.x)
    private fun secret(k: Int): Double = x * k
    fun viaPrivate(ks: List<Int>): List<Double> = ks.map(::secret)
    fun viaPrivate2(ks: List<Int>): List<Double> = ks.map(this::secret)
    fun show(prefix: String = "<", vararg xs: Int): String = "$prefix$x,$y ${xs.size}"
    fun split(): Pair<V, V> = Pair(V(x, 0.0), V(0.0, y))
    fun lazyDot(): () -> Double = { val f = ::dot; f(this) }
    fun norm2(): Double = let(::dot)
    fun plusAll(vs: List<V>): V = vs.fold(this, V::add)
    fun add(o: V): V = V(x + o.x, y + o.y)
    fun hasNull(o: V?): Boolean = o == null
    companion object { fun of(d: Double): V = V(d, d); val ONE = V(1.0, 1.0) }
}

value class Id(val raw: Int) : Comparable<Id> {
    fun add(n: Int): Id = Id(raw + n)
    override fun compareTo(other: Id): Int = raw - other.raw
    fun max(o: Id?): Id = if (o == null || o < this) this else o
}

value class Names(val l: List<String>) {
    fun has(s: String): Boolean = s in l
    operator fun plus(s: String): Names = Names(l + s)
}

class Sink { val sb = StringBuilder() }

value class Out(val sink: Sink) {
    fun text(s: String) { sink.sb.append(s) }
    fun line(s: String): Out { sink.sb.append(s).append('\n'); return this }
}

inline fun Sink.out(block: Out.() -> Unit): Sink { Out(this).block(); return this }

fun interface Op { fun run(a: V, b: V): Double }

fun useOp(op: Op): Double = op.run(V(1.0, 1.0), V(2.0, 3.0))

val topDot = V::dot
val topBound: (V) -> Double = V.ONE::dot

class Grid(val cells: MutableList<V>) {
    var reads = 0
    operator fun get(i: Int): V { reads++; return cells[i] }
}

fun maybe(b: Boolean): V? = if (b) V(4.0, 5.0) else null
fun maybeId(b: Boolean): Id? = if (b) Id(7) else null

fun smart(v: V?, id: Id?): String {
    val a = if (v != null) v::dot else null
    val b = if (id != null) id::add else null
    return "${a?.invoke(V.ONE)} ${b?.invoke(1)}"
}

fun main() {
    val vs = listOf(V(3.0, 4.0), V(1.0, 2.0))
    println(vs.map(V::area))
    println(vs.map { v -> listOf(2.0, 3.0).map(v::twice) })
    val tw = V::twice
    println(tw(vs[0], 10.0))
    println(vs.map(V::toString))
    println(vs.map(V::hashCode).distinct().size)
    println(vs.map(vs[0]::equals))
    println(vs[0]::toString.invoke())
    println(vs.sortedWith(V::compareTo))
    println(vs.sortedBy(V::x))
    println(vs.map(vs[1]::compareTo))
    println(vs[0].viaPrivate(listOf(1, 2)))
    println(vs[0].viaPrivate2(listOf(1, 2)))
    val sh: (V) -> String = V::show
    println(sh(vs[0]))
    val sh2: () -> String = vs[0]::show
    println(sh2())
    val sh3 = V::show
    println(sh3(vs[0], "p", intArrayOf(1, 2)))
    val un: (V, V) -> Unit = V::dot
    println(un(vs[0], vs[1]))
    println(vs.map(V::split))
    val sp = vs[0]::split
    val (l, r) = sp()
    println("$l $r")
    println(vs[0].lazyDot()())
    println(vs[0].norm2())
    println(vs[0].plusAll(vs))
    println(vs.map(V::hasNull.let { f -> { v: V -> f(v, null) } }))
    println(useOp(V::dot))
    println(useOp(Op(V::dot)))
    println(topDot(vs[0], vs[1]))
    println(topBound(vs[0]))
    val g = Grid(vs.toMutableList())
    val gd = g[0]::dot
    g.cells[0] = V(100.0, 100.0)
    println("${gd(V.ONE)} ${gd(V.ONE)} ${g.reads}")
    println(smart(null, null))
    println(smart(vs[0], Id(4)))
    println(maybe(true)?.let { it::dot }?.invoke(V.ONE))
    println(maybe(false)?.let { it::dot }?.invoke(V.ONE))
    println(listOf(1, 2).map(maybeId(true)!!::add))
    val md = maybe(true)!!::dot
    println(md(V.ONE))
    println(with(vs[0]) { vs.map(::dot) })
    println(vs[0].run { vs.map(this::dot) })
    val ids = listOf(Id(3), Id(9), Id(1))
    println(ids.sortedWith(Id::compareTo))
    println(ids.reduce(Id::max))
    println(listOf(Id(5), null).map(Id(4)::max))
    println(ids.map(Id(4)::max))
    println(ids.map(Id::toString))
    println(ids.map(Id(9)::equals))
    val names = Names(listOf("a", "b"))
    println(listOf("a", "c").filter(names::has))
    println(listOf("x", "y").fold(names, Names::plus))
    print(Sink().out { listOf("a", "b").forEach(::text); listOf("c").map(this::line) }.sb)
    for (v in vs) { val f = v::area; println(f()) }
    val fs = vs.map { it::area }
    println(fs.map { it() })
    println(vs.zip(vs, V::add).map(V::area).sumOf { it })
    val any: Any = vs[0]
    if (any is V) println(any::dot.invoke(V.ONE))
}
