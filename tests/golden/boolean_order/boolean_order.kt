// P-496: `Boolean` is Comparable, false < true: the operators, sorting, max / min and comparators
data class T(val name: String, val done: Boolean, val urgent: Boolean?)
enum class E { A, B }
fun <T : Comparable<T>> top(a: T, b: T): T = if (a > b) a else b
fun cmp(a: Boolean, b: Boolean): String = "${a < b} ${a <= b} ${a > b} ${a >= b} ${a.compareTo(b)}"
fun lt(a: Boolean?, b: Boolean): Boolean = a != null && a < b
var n = 0
fun side(b: Boolean): Boolean { n++; return b }
fun main() {
    for (a in listOf(false, true)) for (b in listOf(false, true)) println(cmp(a, b))
    println(!(true < false)); println(side(true) > side(false)); println(n)
    val bs = listOf(true, false, true, false)
    println(bs.sorted()); println(bs.sortedDescending()); println(emptyList<Boolean>().sorted())
    println(bs.max()); println(bs.min()); println(bs.maxOrNull()); println(emptyList<Boolean>().maxOrNull()); println(emptyList<Boolean>().minOrNull())
    println(runCatching { emptyList<Boolean>().max() }.exceptionOrNull() is NoSuchElementException)
    val ts = listOf(T("a", true, null), T("b", false, true), T("c", true, false), T("d", false, null))
    println(ts.sortedBy { it.done }.map { it.name }); println(ts.sortedByDescending { it.done }.map { it.name })
    println(ts.sortedWith(compareBy { it.done }).map { it.name }); println(ts.sortedWith(compareByDescending { it.done }).map { it.name })
    println(ts.sortedWith(compareBy<T> { it.done }.thenBy { it.name }).map { it.name })
    println(ts.sortedWith(compareBy<T> { it.urgent }.thenByDescending { it.name }).map { it.name })
    println(ts.sortedWith { x, y -> x.done.compareTo(y.done) }.map { it.name })
    println(ts.maxBy { it.done }.name); println(ts.minBy { it.done }.name); println(ts.maxByOrNull { it.done }?.name); println(emptyList<T>().minByOrNull { it.done })
    val m = mutableListOf(true, false, true); m.sort(); println(m); m.sortDescending(); println(m)
    val mt = ts.toMutableList(); mt.sortBy { it.done }; println(mt.map { it.name }); mt.sortByDescending { it.done }; println(mt.map { it.name })
    println(maxOf(true, false)); println(minOf(true, false)); println(maxOf(false, false)); println(top(false, true)); println(top(true, false))
    println(compareValues(true, false)); println(compareValues(null, false))
    println(true.coerceAtMost(false)); println(false.coerceAtLeast(true)); println(true.coerceIn(false, true))
    println(sequenceOf(true, false).sorted().toList()); println(sequenceOf("a", "bb", "c").sortedBy { it.length > 1 }.toList())
    println(setOf(true, false).sorted()); println(arrayOf(true, false).sorted()); val ar = arrayOf(true, false); ar.sort(); println(ar.toList())
    println(mapOf("x" to true, "y" to false).entries.sortedBy { it.value }.map { it.key })
    println(bs.sortedBy { !it }); println(ts.sortedBy { it.done && it.urgent == null }.map { it.name })
    println(lt(null, true)); println(lt(false, true))
}
