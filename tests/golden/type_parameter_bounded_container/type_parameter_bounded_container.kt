// P-620: a container of `S` where one of `T` is expected, `S : T`: an `Iterable` is a view and a spread a copy; anything else is a diagnostic (the golden
// `type_parameter_bounded_container_errors`), and these are the copies it names.

open class Sh(val n: String)
class Sq(n: String) : Sh(n)
class Out<out A>(val a: A)

fun <T, S : T> maps(m: Map<String, S>): Map<String, T> = m.mapValues<String, S, T> { it.value }
fun <T, S : T> sets(m: Set<S>): Set<T> = m.map<S, T> { it }.toSet()
fun <T, S : T> mutable(m: MutableList<S>): MutableList<out T> = m.map<S, T> { it }.toMutableList()
fun <T, S : T> arrays(m: Array<S>): List<T> = m.map<S, T> { it }
fun <T, S : T> nested(m: List<List<S>>): List<List<T>> = m.map<List<S>, List<T>> { it }
fun <T, S : T> inMaps(m: List<Map<String, S>>): List<Map<String, T>> = m.map<Map<String, S>, Map<String, T>> { x -> x.mapValues<String, S, T> { it.value } }
fun <T, S : T> out(m: Out<S>): Out<T> = Out<T>(m.a)

// an Iterable is a view, not a copy
fun <T, S : T> iterable(m: Iterable<S>): Iterable<T> = m
fun <T, S : T> nullableIterable(m: Iterable<S>?): Iterable<T>? = m
fun <T, S : T> setAsIterable(m: Set<S>): Iterable<T> = m
fun <T, S : T> mutableSetAsIterable(m: MutableSet<S>): Iterable<T> = m
fun <T, S : T> collection(m: Collection<S>): Collection<T> = m
fun <T, S : T> list(m: List<S>): Iterable<T> = m
fun <T, S : T> mutableAsList(m: MutableList<S>): List<T> = m
fun <T, S : T> mutableAsIterable(m: MutableList<S>): Iterable<T> = m

fun <T> take(vararg x: T): Int = x.size
// a spread is a copy in Kotlin too
fun <T, S : T> spread(a: Array<S>, t: T): Int = take<T>(*a) + take<T>(t, *a)

fun <T> names(x: Iterable<T>, f: (T) -> String) = x.joinToString { f(it) }

class Holder<T, S : T>(src: Iterable<S>) {
    val wide: Iterable<T> = src
}

fun <T, S : T> argument(src: Iterable<S>, f: (T) -> String): String {
    val v: Iterable<T> = src
    return names<T>(src, f) + names(v, f) + names(Holder<T, S>(src).wide, f)
}

fun main() {
    val a = Sq("a")
    val b = Sq("b")
    val n: (Sh) -> String = { it.n }
    println(maps<Sh, Sq>(mapOf("k" to a)).values.first().n)
    println(sets<Sq, Sq>(setOf(a)).size)
    println(mutable<Sh, Sq>(mutableListOf(a, b))[1].n)
    println(arrays<Sh, Sq>(arrayOf(a, b))[1].n)
    println(nested<Sh, Sq>(listOf(listOf(a), listOf(b)))[1][0].n)
    println(inMaps<Sh, Sq>(listOf(mapOf("k" to b)))[0]["k"]?.n)
    println(out<Sh, Sq>(Out(a)).a.n)
    for (x in iterable<Sh, Sq>(listOf(a, b))) print(x.n)
    println()
    println(nullableIterable<Sh, Sq>(null) == null)
    println(names(nullableIterable<Sh, Sq>(listOf(a))!!, n))
    println(names(setAsIterable<Sh, Sq>(setOf(a)), n))
    val ms = mutableSetOf(a)
    val view = mutableSetAsIterable<Sh, Sq>(ms)
    ms.add(b)
    println(view.count())
    val ml = mutableListOf(a)
    val lv = mutableAsIterable<Sh, Sq>(ml)
    ml.add(b)
    println(names(lv, n))
    println(names(collection<Sh, Sq>(listOf(a, b)), n))
    println(names(list<Sh, Sq>(listOf(b)), n))
    println(mutableAsList<Sh, Sq>(mutableListOf(b)).size)
    println(spread<Sh, Sq>(arrayOf(a, b), a))
    println(argument<Sh, Sq>(listOf(a, b), n))
    val mutableOfIterable: Iterable<Sq> = listOf(b)
    println(names(iterable<Sh, Sq>(mutableOfIterable), n))
}
