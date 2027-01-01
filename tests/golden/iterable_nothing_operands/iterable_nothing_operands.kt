// P-877: an `Iterable<Nothing>` as an operand; one of a class of the program is walked when and as often as on the JVM
class Never(val name: String) : Iterable<Nothing> {
    override fun iterator(): Iterator<Nothing> {
        println("walk $name")
        return object : Iterator<Nothing> {
            override fun hasNext(): Boolean { println("hasNext"); return false }
            override fun next(): Nothing = throw NoSuchElementException("none")
        }
    }
    override fun toString() = "Never($name)"
}
class Failing : Iterable<Nothing> { override fun iterator(): Iterator<Nothing> = throw IllegalStateException("no iterator") }
class Next : Iterable<Nothing> { override fun iterator() = object : Iterator<Nothing> { override fun hasNext() = true; override fun next(): Nothing = error("next") } }
fun <T> arg(x: T): T { println("arg"); return x }
fun left(): Iterable<Nothing> { println("left"); return Never("left") }
fun <T> own(xs: Iterable<T>, x: T): Int { var n = 0; for (y in xs) if (y == x) n++; return n }
fun <T> first(xs: Iterable<T>, x: T): T = xs.firstOrNull() ?: x
inline fun <T> Iterable<T>.twice(x: T): List<T> { val a = this + x; return a + this }
fun strings(xs: Iterable<String>) = xs.joinToString()
fun orNull(xs: Iterable<Int>?) = xs?.count()
fun main() {
    val none: Iterable<Nothing> = listOf(1).mapNotNull { null }
    println(none + 1.0); println(none + "a"); println(none + 1); println(none + listOf(1, 2)); println(none + setOf(1)); println(none + arrayOf(1)); println(none + sequenceOf(1)); println(none + null)
    println(none.plus('c')); println(none.plusElement(1)); println(none - 1); println(none - listOf(1)); println(none.minusElement("a")); println(none - arrayOf(1)); println(none - sequenceOf(1))
    println(listOf(1.0) + none); println(listOf(1.0) - none); println(setOf("a") + none); println(setOf("a") - none); println((sequenceOf(1) + none).toList()); println((sequenceOf(1) - none).toList())
    println(none union listOf(1)); println(none intersect listOf(1)); println(none subtract listOf(1)); println(listOf(1) union none); println(listOf(1) intersect none); println(listOf(1) subtract none)
    val w: List<Any> = none + 1; println(w); val x = none + Pair(1, "a"); println(x[0].second)
    val m = mutableListOf(1); m += none; m.addAll(none); m -= none; println(m); println(m.removeAll(none)); println(m.retainAll(none)); println(m)
    val s = mutableSetOf("a"); s += none; s.addAll(none); s -= none; println(s); val d = ArrayDeque(listOf(1)); d.addAll(none); d += none; println(d); println(d + none)
    println(none.zip(listOf(1))); println(listOf(1).zip(none)); println(none.toList()); println(none.map { it }); println(none.count()); println(none.toCollection(mutableListOf<Int>()))
    println(listOf(1, 2).flatMap { none }); println(listOf(none, listOf(1)).flatten()); println(own(none, 1)); println(first(none, "x")); println(none.twice(1)); println(strings(none)); println(orNull(none))
    println(mapOf(1 to 2) - none); println(mapOf(1 to 2) + none)
    val n = Never("n")
    println(n + arg(1)); println(n.plus(arg("a"))); println(left() + arg(1)); println(left() + listOf(arg(1))); println(n + Never("m")); println(n - arg(1)); println(n - listOf(arg(1))); println(n - emptyList<Int>())
    println(listOf(1) + n); println(listOf(1) - n); println(emptyList<Int>() - n); println(setOf(1) + n); println(setOf(1) - n); println(n union listOf(arg(1))); println(n intersect setOf(1)); println(n subtract setOf(1))
    println(listOf(1) union n); println(listOf(1) intersect n); println(listOf(1) subtract n); println(n.twice(1)); println(strings(n)); println(own(n, 2)); println(first(n, 2)); println(orNull(n)); println(n)
    val seq = sequenceOf(1) + n; println("made"); println(seq.toList()); val sq2 = sequenceOf(1) - n; println("made"); println(sq2.toList())
    m.add(1); m += n; m.addAll(n); m -= n; println(m); d += n; println(d); println(mapOf(1 to 2) - n); println(mapOf(1 to "a") + n); val mm = mutableMapOf(1 to 2); mm += n; mm -= n; println(mm)
    println(if (n + 1 == listOf(1)) "same" else "other"); val k = n.plus(1).size; println(k)
    try { println(Failing() + arg(1)) } catch (e: IllegalStateException) { println(e.message) }
    try { println(listOf(1) + Failing()) } catch (e: IllegalStateException) { println(e.message) }
    try { println(Next() + arg(1.0)) } catch (e: IllegalStateException) { println(e.message) }
    val q: Iterable<Nothing>? = if (k > 0) null else n; println(orNull(q)); println(q?.plus(1)); println(q.orEmpty2() + 1)
    val a: Iterable<Nothing> = n; println(a + 1.5); val o: Iterable<Nothing> = object : Iterable<Nothing> { override fun iterator() = emptyList<Nothing>().iterator() }; println(o + 2)
    val st: Iterable<Nothing> = emptySet<Nothing>(); println(st + 1); val dq: Iterable<Nothing> = ArrayDeque<Nothing>(); println(dq + "q");
}
fun <T> Iterable<T>?.orEmpty2(): Iterable<T> = this ?: emptyList()
