// P-550: more places of an anonymous object that uses a type parameter: interface and property bodies, lambdas, default arguments, inline functions, a superclass with constructor arguments
interface P<T> { fun next(): T }
interface Node<K, V> { val key: K; var value: V; val left: Node<K, V>? }
interface Visitor<T, R> { fun visit(t: T): R; fun leave(t: T) {} }

interface Source<T> {
    fun all(): List<T>
    fun first(): P<T> { val xs = all(); return object : P<T> { override fun next(): T = xs[0] } }
    fun viaThis(): P<T> = object : P<T> { override fun next(): T = all()[0] }
}
class Ints : Source<Int> { override fun all() = listOf(4, 5) }

class Tree<K, V>(val k: K, val v: V) {
    fun node(child: Node<K, V>?): Node<K, V> = object : Node<K, V> {
        override val key: K = k
        override var value: V = v
        override val left: Node<K, V>? = child
        override fun toString() = "($key=$value, $left)"
    }
    val lazyNode: Node<K, V> by lazy { node(null) }
    val getter: P<K> get() = object : P<K> { override fun next(): K = k }
}

fun <T> withDefault(x: T, p: Visitor<T, T> = object : Visitor<T, T> { override fun visit(t: T): T = t }): T = p.visit(x)
fun <T> List<T>.pager(size: Int): Iterator<List<T>> = object : Iterator<List<T>> {
    var at = 0
    init { if (size < 1) throw IllegalArgumentException("size") }
    override fun hasNext() = at < this@pager.size
    override fun next(): List<T> { val r = subList(at, minOf(at + size, this@pager.size)); at += size; return r }
}
fun <T, R> walk(xs: List<T>, v: Visitor<T, R>): List<R> = xs.map { val r = v.visit(it); v.leave(it); r }
fun <T> trace(xs: List<T>): String {
    val sb = StringBuilder()
    var n = 0
    var last: T? = null
    val r = walk(xs, object : Visitor<T, Int> { override fun visit(t: T): Int { sb.append(t); last = t; return n++ }; override fun leave(t: T) { sb.append('.') } })
    return "$sb $r $n $last"
}
inline fun <reified T> only(xs: List<Any?>): P<List<T>> = object : P<List<T>> { override fun next(): List<T> = xs.filterIsInstance<T>() }
inline fun <T, R> wrap(p: P<T>, crossinline f: (T) -> R): P<R> = object : P<R> { override fun next(): R = f(p.next()) }
fun <A> twice(p: P<A>): P<P<A>> = wrap(wrap(p) { listOf(it) }) { xs -> object : P<A> { override fun next(): A = xs[0] } }
fun <T> chain(x: T): P<T> { val f = { y: T -> object : P<T> { override fun next(): T = y } }; return f(x) }
fun <T> selfRef(x: T): P<T> = object : P<T> { fun me(): P<T> = this; fun inner(): P<T> { val o = this; return object : P<T> { override fun next(): T = o.value() } }; fun value(): T = x; override fun next(): T = me().let { inner().next() } }
fun <T> objs(x: T): List<P<T>> = List<P<T>>(2) { i -> object : P<T> { override fun next(): T { println("i$i"); return x } } }
fun <T> unused(x: T): P<Int> = object : P<Int> { override fun next() = 1 }
fun <T> cast(x: Any?): P<T?> = object : P<T?> { @Suppress("UNCHECKED_CAST") override fun next(): T? = x as T? }
fun <T> setter(x: T): P<T> { var cur = x; val w = object { fun put(y: T) { cur = y } }; w.put(x); return object : P<T> { override fun next(): T = cur } }
fun <T : Comparable<T>> maxer(): Visitor<List<T>, List<T>> = object : Visitor<List<T>, List<T>> { override fun visit(t: List<T>): List<T> { var m: T? = null; for (e in t) { val c = m; if (c == null || c < e) m = e }; val r = m; return if (r == null) listOf() else listOf(r) } }
abstract class Shape<T>(val t: T) { abstract fun d(): String; val got = "g" }
fun <T> shape(x: T, y: List<T>): Shape<List<T>> = object : Shape<List<T>>(y) { val z = x; val w = listOf(x); override fun d() = "$t $z $w $got" }
class Holder<T>(private val xs: MutableList<T>) { fun adder(): Visitor<T, Boolean> = object : Visitor<T, Boolean> { override fun visit(t: T) = xs.add(t) }; fun n() = xs.size }

fun main() {
    println(Ints().first().next()); println(Ints().viaThis().next())
    val t = Tree("a", 1); val n = t.node(t.node(null)); n.value = 5; println(n); println(t.lazyNode.key); println(t.getter.next())
    println(withDefault(3)); println(withDefault("s"))
    val p = listOf(1, 2, 3).pager(2); while (p.hasNext()) println(p.next())
    try { listOf("a").pager(0) } catch (e: IllegalArgumentException) { println(e.message) }
    println(trace(listOf("a", "b"))); println(trace(emptyList<Int>()))
    println(only<String>(listOf(1, "a", null)).next()); println(wrap(chain(2)) { it * 2.5 }.next()); println(twice(chain("tw")).next().next())
    println(selfRef("me").next()); println(objs(7).map { it.next() }); println(unused("x").next()); println(cast<Int?>(null).next())
    println(setter(9).next()); println(maxer<Int>().visit(listOf(1, 5, 2))); println(maxer<String>().visit(listOf("a", "c")))
    println(shape(1, listOf(2)).d()); println(shape("x", listOf()).t)
    val h = Holder(mutableListOf("a")); println(h.adder().visit("b")); println(h.n())
}
