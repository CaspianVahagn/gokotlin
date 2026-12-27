// P-665: `maxOf` / `minOf` of three Floats, `maxOf { }` with a Float, `compareValuesBy`
data class P(val name: String, val age: Int, val w: Double? = null)
class V(val x: Float, val y: Float) : Comparable<V> { override fun compareTo(other: V) = compareValuesBy(this, other, { it.x }, { it.y }) }
class W(val p: P) : Comparable<W> { override fun compareTo(other: W): Int = compareValuesBy(this, other) { it.p.age } }
fun say(s: String): String { println(s); return s }
fun <T> byAll(a: T, b: T, vararg s: (T) -> Comparable<*>?) = compareValuesBy(a, b, *s)
fun main() {
    val nan = Float.NaN; val z = 0f
    println("${maxOf(1f, 2f, 3f)} ${minOf(1f, 2f, 3f)} ${maxOf(1f, nan, 2f)} ${minOf(z, 1f, -z)} ${maxOf(-z, z, -z)} ${minOf(nan, 1f, 2f)}")
    for (xs in listOf(listOf(1f, nan, 2f), listOf(z, -z), listOf(-z, z), listOf(3f, 1f))) {
        val s: Set<Float> = xs.toSet(); val i: Iterable<Float> = xs
        println("${xs.maxOf { it }} ${xs.minOf { it }} ${xs.maxOfOrNull { it }} ${xs.minOfOrNull { it }}")
        println("${i.maxOf { it }} ${i.minOf { it }} ${i.maxOfOrNull { it }} ${i.minOfOrNull { it }} ${s.maxOf { it }} ${s.minOf { it }}")
        println("${xs.asSequence().maxOf { it }} ${xs.asSequence().minOf { it }} ${xs.asSequence().maxOfOrNull { it }} ${xs.asSequence().minOfOrNull { it }}")
        println("${xs.toFloatArray().maxOf { it }} ${xs.toFloatArray().minOf { it }} ${xs.toTypedArray().maxOfOrNull { it }} ${xs.toTypedArray().minOfOrNull { it }}")
    }
    val m = mapOf("a" to 1f, "b" to 2f)
    println("${m.maxOf { it.value }} ${m.minOf { it.value }} ${m.maxOfOrNull { it.value }} ${"abc".maxOf { it.code * 0.5f }} ${"abc".minOf { it.code * 0.5f }}")
    println("${listOf(1, 2).maxOf { it }} ${listOf(1, 2).maxOf { it.toLong() }} ${listOf(1, 2).maxOf { it * 0.5 }} ${listOf(1, 2).maxOf { it * 0.5f }}")
    println(emptyList<Int>().maxOfOrNull { it * 1f })
    try { println(emptyList<Int>().maxOf { it * 1f }) } catch (e: NoSuchElementException) { println("empty") }
    val a = P("a", 3); val b = P("b", 2, 1.5)
    println("${compareValuesBy(a, b) { it.name }} ${compareValuesBy(a, b) { it.age }} ${compareValuesBy(a, b) { it.w }} ${compareValuesBy(b, a) { it.w }} ${compareValuesBy(a, a) { it.w }}")
    println("${compareValuesBy(a, b, { it.name.length }, { it.age })} ${compareValuesBy(a, b, { 1 }, { true }, { it.name })} ${compareValuesBy(a, b, { 1 }, { true }, { 'c' }, { it.age })} ${compareValuesBy(a, a, { it.name }, { it.age })}")
    println("${byAll(a, b, { it.name }, { it.age })} ${byAll(b, a, P::age)} ${compareValuesBy(a, b, P::name, P::age)}")
    println("${compareValuesBy("B", "a", String.CASE_INSENSITIVE_ORDER) { it }} ${compareValuesBy(a, b, reverseOrder<Int>()) { it.age }}")
    println("${compareValuesBy("x", "yy", { say(it).length }, { say(it) })}")
    println("${compareValuesBy(1f, nan) { it }} ${compareValuesBy(z, -z) { it }} ${compareValuesBy(null as P?, a) { it?.name }}")
    println("${V(1f, 2f) < V(1f, 3f)} ${V(nan, 1f) > V(1f, 1f)} ${listOf(W(a), W(b)).sorted().map { it.p.name }}")
    try { println(byAll(1, 2)) } catch (e: IllegalArgumentException) { println(e.message) }
}
