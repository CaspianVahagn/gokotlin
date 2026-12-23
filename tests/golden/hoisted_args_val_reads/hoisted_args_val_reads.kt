// P-450 (MQ-019): an argument that reads a `val` field of a parameter, a local `val` or a top-level `val` needs no temporary when a later argument needs statements. A `var` (the
// property or the receiver), a getter, a property of an interface or an open class, a delegated one and a `!!` keep the temporary (P-232: Kotlin evaluates the arguments in order).
class Local(val topic: String, val qos: Int, val extra: Long?)
class Message(val topic: String, val qos: Int, val expiresAt: Long?) { override fun toString() = "$topic/$qos/$expiresAt" }
var calls = 0
fun stamp(): Long {
    calls++
    return 7
}

fun fromLocal(p: Local): Message = Message(p.topic, p.qos, p.extra?.let { stamp() + it })
class Deep(val l: Local, var v: Local, val list: MutableList<Int>)
fun deep(d: Deep): Message = Message(d.l.topic, d.v.qos, d.l.extra?.let { d.v = Local("new", 99, null); stamp() + it })
fun reassigned(q: Local): Message {
    var p = q
    return Message(p.topic, p.qos, p.extra?.let { p = Local("other", 50, null); stamp() + it })
}

fun nullable(p: Local?): Message? {
    if (p == null) return null
    return Message(p.topic, p.qos, p.extra?.let { stamp() + it })
}

fun bang(p: Local?, q: Local): String = try { Message(q.topic, p!!.qos, q.extra?.let { stamp() + it }).toString() } catch (e: NullPointerException) { "npe" }
open class Opened(open val a: String, val b: Int)
class Sub(var n: Int) : Opened("x", 4) { override val a: String get() = "a${n++}" }
class Get(var c: Int) { val g: Int get() = c; val lz: Int by lazy { calls }; val f = 3 }
fun opened(o: Opened, x: Long?): Message = Message(o.a, o.b, x?.let { println(o.a); stamp() + it })
fun sub(o: Sub, x: Long?): Message = Message(o.a, o.b, x?.let { println(o.a); stamp() + it })
fun getter(o: Get, x: Long?): String = listOf(o.g, o.f, o.c, x?.let { o.c = 9; o.c }).toString()
fun lz(o: Get, x: Long?): String = listOf<Long?>(o.lz.toLong(), x?.let { stamp() }).toString()
fun mlist(d: Deep, x: Long?): String = listOf(d.list.size, d.list, x?.let { d.list.add(4); 1 }).toString()
interface Named { val name: String }
class Nm(var i: Int) : Named { override val name: String get() = "n${i++}" }
fun iface(n: Named, x: Long?) = Message(n.name, 1, x?.let { println(n.name); it })
val TOP = Local("top", 3, 5L)
fun top(): Message = Message(TOP.topic, TOP.qos, TOP.extra?.let { stamp() + it })
class Holder(val inner: Local, x: Long?) { val m = Message(inner.topic, inner.qos, x?.let { stamp() + it }); fun again(x: Long?) = Message(inner.topic, inner.qos, x?.let { stamp() + it }) }
data class Dt(val a: Int, val b: Int) { fun sum(x: Int?) = Dt(a, b).let { d -> d.a + d.b + (x?.let { calls = 0; it } ?: 0) } }
fun str(p: Local, x: Int?) = "${p.topic}-${p.qos}-${x?.let { stamp() }}" + p.topic
fun two(a: Int, b: Int?): String = "$a,$b"

// `val`s of the stdlib that change: a temporary; the size of an array and the length of a String do not
fun sizes() {
    val sb = StringBuilder("ab")
    val xs = mutableListOf(1)
    println(two(sb.length, xs.firstOrNull()?.let { sb.append("ccc"); it }))
    println(two(xs.size, xs.firstOrNull()?.let { xs.add(5); it }))
    val m = HashMap<Int, Int>()
    println(two(m.size, xs.firstOrNull()?.let { m[1] = 2; it }))
    val arr = IntArray(3)
    println(two(arr.size, xs.firstOrNull()?.let { arr[1] = 2; it }))
    val s = "str"
    println(two(s.length, xs.firstOrNull()?.let { arr[1] = 2; it }))
}

fun main() {
    sizes()
    println(fromLocal(Local("t", 1, 2L))); println(fromLocal(Local("t", 1, null))); println(deep(Deep(Local("d", 2, 3L), Local("v", 4, 5L), mutableListOf())))
    println(reassigned(Local("r", 1, 1L))); println(nullable(Local("n", 1, 1L))); println(nullable(null)); println(bang(null, Local("b", 1, 1L))); println(calls)
    println(opened(Sub(1), 5L)); println(sub(Sub(1), 5L)); println(getter(Get(2), 1L)); println(lz(Get(2), 1L)); println(mlist(Deep(TOP, TOP, mutableListOf(1)), 3L)); println(iface(Nm(1), 2L))
    println(top()); println(Holder(TOP, 4L).m); println(Holder(TOP, 4L).again(6L)); println(Dt(1, 2).sum(3)); println(str(TOP, 4))
}
