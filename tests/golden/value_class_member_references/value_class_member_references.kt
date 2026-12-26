// P-644 (GG-002): references to members of a value class, unbound `V::dot` and bound `v::dot` (the receiver is evaluated once, where the reference is).
interface Shape { fun area(): Double; val label: String }

value class V(val x: Double, val y: Double) : Shape {
    infix fun dot(o: V) = x * o.x + y * o.y
    operator fun plus(o: V) = V(x + o.x, y + o.y)
    operator fun unaryMinus() = V(-x, -y)
    operator fun get(i: Int) = if (i == 0) x else y
    fun norm(): Double = dot(this)
    fun half(): V? = if (x > 1.0) V(x / 2, y / 2) else null
    fun orElse(o: V?): V = o ?: this
    fun <T> tagged(t: T): String = "$t:$x"
    override fun area() = x * y
    override val label: String get() = "V$x"
    val sum: Double get() = x + y
    fun show(prefix: String = "<", vararg xs: Int): String = "$prefix$x,$y ${xs.size}"
    fun selfRef(): (V) -> Double = ::dot
    fun selfRef2(): (V) -> Double = this::dot
    inline fun twice(f: (Double) -> Double): Double = f(f(x))
}

value class Id(val raw: Int) {
    fun next(): Id = Id(raw + 1)
    fun add(n: Int): Id = Id(raw + n)
    fun same(o: Id): Boolean = raw == o.raw
    fun prev(): Id? = if (raw > 0) Id(raw - 1) else null
}

value class Wrap(val s: String?) {
    fun len(k: Int): Int = (s?.length ?: -1) + k
}

fun V.ext(o: V): Double = x - o.x
fun V?.orZero(): V = this ?: V(0.0, 0.0)

var made = 0
fun make(): V { made++; return V(made.toDouble(), 1.0) }

fun apply2(a: V, b: V, f: (V, V) -> Double): Double = f(a, b)
inline fun apply2i(a: V, b: V, f: (V, V) -> Double): Double = f(a, b)
fun call1(v: V, f: (V) -> Double): Double = f(v)
inline fun call1i(v: V, f: (V) -> Double): Double = f(v) + f(v)
fun <T, R> gen(t: T, f: (T) -> R): R = f(t)

class Holder(var v: V) { fun ref(): (V) -> Double = v::dot }

fun main() {
    val vs = listOf(V(1.0, 2.0), V(3.0, 4.0))
    println(vs.zip(vs, V::dot))
    println(vs.map(vs[0]::dot))
    println(vs.map(V::norm))
    println(vs.map(V::unaryMinus))
    println(vs.reduce(V::plus))
    println(vs.map(V::x))
    println(vs.map(V::sum))
    println(vs.map(V::label))
    println(vs.map(V::half))
    println(vs.map(V::area))
    println(vs.map(Shape::area))
    val r = V::dot
    println(r(vs[0], vs[1]))
    println(r.invoke(vs[1], vs[1]))
    // the receiver is evaluated once
    val b = make()::dot
    println(b(vs[0]) + b(vs[0]))
    println(made)
    var w = V(1.0, 1.0)
    val bw = w::dot
    w = V(5.0, 5.0)
    println(bw(V(1.0, 1.0)))
    val hw = w::half
    w = V(0.0, 5.0)
    println(hw())
    val h = Holder(V(1.0, 0.0))
    val hr = h.ref()
    h.v = V(9.0, 9.0)
    println(hr(V(1.0, 1.0)))
    println(apply2(vs[0], vs[1], V::dot))
    println(apply2i(vs[0], vs[1], V::dot))
    println(call1(vs[0], vs[1]::dot))
    println(call1i(vs[0], make()::dot))
    println(made)
    println(gen(vs[0], V::norm))
    println(gen(vs[0], vs[1]::plus))
    println(gen(vs[0], V::half))
    val o: (V, V?) -> V = V::orElse
    println(o(vs[0], null))
    println(o(vs[0], vs[1]))
    println(vs.map(vs[0]::orElse))
    println(vs[0].selfRef()(vs[1]))
    println(vs[0].selfRef2()(vs[1]))
    println(vs[0].twice(::kotlinDouble))
    // single property
    val ids = listOf(Id(1), Id(2))
    println(ids.map(Id::next))
    println(ids.map(Id::raw))
    println(ids.zip(ids, Id::same))
    println(listOf(1, 2).map(ids[0]::add))
    println(ids.map(Id::prev).map { it?.raw })
    val n = Id(0)::prev
    println(n())
    println(listOf(Wrap("ab"), Wrap(null)).map { it.len(1) })
    println(listOf(1, 2).map(Wrap("ab")::len))
    println(gen(Wrap(null)) { Wrap::len.invoke(it, 4) })
    // extensions
    println(vs.zip(vs, V::ext))
    println(listOf(vs[0], null).map(V?::orZero))
    // a nullable receiver
    val nv: V? = vs[0]
    println(nv?.let(vs[1]::dot))
    println(nv?.run(V::norm))
    val sh: Shape = vs[1]
    val sr = sh::area
    println(sr())
    val f: () -> Double = if (made > 0) vs[0]::norm else vs[1]::norm
    println(f())
}

fun kotlinDouble(x: Double) = x * 2
