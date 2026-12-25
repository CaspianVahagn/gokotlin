// P-550: an anonymous object that uses a type parameter of the declaration around it is a generic Go struct: functions, members, nested objects, bounds, P<T?>, captured values and vars
interface P<T> { fun next(): T }
interface Src<out T> { val size: Int; fun at(i: Int): T; fun orNull(i: Int): T? = if (i < size) at(i) else null }
interface Named { val name: String }
data class Cat(override val name: String, val age: Int) : Named
fun interface Mapper<A, B> { fun map(a: A): B }

fun <T> of(xs: List<T>): P<T> = object : P<T> { override fun next(): T = xs.last() }

fun <T> src(vararg xs: T): Src<T> {
    val all = xs.toList()
    return object : Src<T> {
        override val size: Int get() = all.size
        override fun at(i: Int): T = all[i]
    }
}

class Box<A>(val a: A) {
    fun <B> pair(b: B): P<Pair<A, B>> = object : P<Pair<A, B>> { override fun next() = Pair(a, b) }
    fun self(): P<Box<A>> = object : P<Box<A>> { override fun next(): Box<A> = this@Box }
    fun <A> shadow(x: A): P<String> = object : P<String> { val y: A = x; override fun next() = "$y ${this@Box.a}" }
    private val o = object { val x: A = a; fun two() = listOf(x, x) }
    fun f(): A = o.x
    fun g() = o.two()
    fun size(): P<Int> = object : P<Int> { override fun next() = "$a".length }
}

private fun <T> mk(x: T, n: Int) = object { val v = x; val w = n; fun list(): List<T> = List(n) { v } }
fun useMk() = mk(5, 2).v + mk("abc", 1).v.length + mk(2.5, 3).list().size

// a var shared with the object
fun <T> counter(start: T, step: (T) -> T): P<T> {
    var cur = start
    var calls = 0
    val p = object : P<T> {
        override fun next(): T { val r = cur; cur = step(cur); calls++; return r }
    }
    p.next()
    if (calls != 1) println("calls $calls")
    return p
}

// nested objects
fun <T, U> nested(t: T, u: U): P<P<Pair<T, U>>> = object : P<P<Pair<T, U>>> {
    val here = t
    override fun next(): P<Pair<T, U>> = object : P<Pair<T, U>> { override fun next() = here to u }
}
fun <T, U> nestedOnlyInner(t: T, u: U): P<P<U>> = object : P<P<U>> {
    override fun next(): P<U> { println(t); return object : P<U> { override fun next() = u } }
}

// bounds
fun <T : Named> names(xs: List<T>): P<String> = object : P<String> { var i = 0; override fun next() = xs[i++ % xs.size].name }
fun <T : Named, L : List<T>> namesOf(xs: L): P<T> = object : P<T> { override fun next(): T = xs.first() }
fun <T : Comparable<T>> largest(a: T, b: T): P<T> = object : P<T> { override fun next(): T = if (a > b) a else b }

// nullable
fun <T> nul(x: T?): P<T?> = object : P<T?> { override fun next(): T? = x }
fun <T> nulPlain(x: T?, d: T): P<T> = object : P<T> { override fun next(): T = x ?: d }
fun <T> nulList(xs: List<T?>, d: T): P<T> = object : P<T> { var i = 0; override fun next(): T { val v: T? = xs[i++]; return v ?: d } }
fun <T> nulCap(x: T?): P<List<T?>> { val k: T? = x; return object : P<List<T?>> { override fun next(): List<T?> = listOf(k, null) } }

// local function captured, member with a type parameter, lambdas
fun <T> local(x: T): P<String> {
    fun show(t: T): String = "<$t>"
    return object : P<String> { override fun next() = show(x) }
}
fun <A, B> beside(a: A, f: (A) -> B): Pair<Mapper<A, B>, P<B>> { val m = Mapper<A, B> { f(it) }; return m to object : P<B> { override fun next(): B = m.map(a) } }

// a superclass
abstract class Base<T>(val first: T) { abstract fun more(): T; fun both(): String = "$first ${more()}" }
fun <T> sub(a: T, b: T): Base<T> = object : Base<T>(a) { override fun more(): T = b; override fun toString() = "sub " + both() }

// inline
inline fun <T> inl(xs: List<T>, crossinline f: (T) -> T): P<T> = object : P<T> { override fun next(): T = f(xs[0]) }
fun <V> callInl(v: V): P<List<V>> = inl(listOf(listOf(v))) { it + it }

// extension, maps and sets
fun <K, V> Map<K, V>.flip(): P<Map<V, K>> { val m = this; return object : P<Map<V, K>> { override fun next(): Map<V, K> { val o = mutableMapOf<V, K>(); for ((k, v) in m) o[v] = k; return o } } }
fun <T> seen(): Mapper<T, Boolean> = object : Mapper<T, Boolean> { val s = mutableSetOf<T>(); override fun map(a: T): Boolean = s.add(a) }
fun <T> iter(xs: List<T>): Iterator<T> = object : Iterator<T> { var i = 0; override fun hasNext() = i < xs.size; override fun next(): T = xs[i++] }
fun <T> iterable(xs: List<T>): Iterable<T> = object : Iterable<T> { override fun iterator(): Iterator<T> = xs.iterator() }

fun main() {
    println(of(listOf(1, 2)).next()); println(of(listOf("a")).next() + "!"); println(of(listOf(Cat("c", 1))).next().age); println(of(listOf(1, null)).next())
    val s = src("x", "y"); println(s.size); println(s.at(1)); println(s.orNull(5)); println(src(1, 2).orNull(1)); println(src(3).orNull(3))
    val b = Box(7); println(b.pair("q").next()); println(b.self().next().a + 1); println(b.shadow('c').next()); println(b.f() + 1); println(b.g()); println(Box("four").size().next())
    println(useMk())
    val c = counter(1) { it * 2 }; println(c.next()); println(c.next())
    println(nested(1, "u").next().next()); println(nestedOnlyInner("t", 2.5).next().next())
    val n = names(listOf(Cat("a", 1), Cat("b", 2))); println(n.next() + n.next() + n.next()); println(namesOf(listOf(Cat("z", 9))).next()); println(largest(3, 4).next()); println(largest("b", "a").next())
    println(nul<Int?>(null).next()); println(nul<Int?>(4).next()); println(nul<String?>("s").next()?.length); println(nulPlain(null, 3).next()); println(nulPlain("x", "y").next())
    val nl = nulList<String?>(listOf("a", null), "d"); println("${nl.next()}${nl.next()}"); println(nulCap<String?>("k").next()); println(nulCap(Cat("n", 2)).next())
    println(local(5).next()); val (m, p) = beside(3) { "b$it" }; println(m.map(1) + p.next())
    println(sub(1, 2)); println(sub("a", "b").both()); println(callInl(1).next()); println(inl(listOf("w")) { it + "1" }.next())
    println(mapOf("a" to 1).flip().next()); val sn = seen<String>(); println("${sn.map("a")} ${sn.map("a")}")
    val it = iter(listOf(1, 2)); while (it.hasNext()) println(it.next()); for (x in iterable(listOf("i", "j"))) println(x); println(iterable(listOf(1, 2, 3)).map { it * 2 })
    val o1 = of(listOf(1)); val o2 = of(listOf(1)); println(o1 == o2); println(o1 == o1); val any: Any = o1; println(any == o1)
    val any2: Any = b.pair(1); println(any2 is Named); 
}
