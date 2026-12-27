// P-664: arrays, lists and sequences of Doubles and Floats have the order of `compareTo`: NaN is the largest, -0.0 is less than 0.0
fun <T : Comparable<T>> smallest(xs: List<T>) = xs.sorted().first()
fun <T : Comparable<T>> ordered(xs: List<T>): List<T> { val m = xs.toMutableList(); m.sort(); return m }
inline fun <T : Comparable<T>> orderedInline(xs: List<T>): List<T> = xs.sorted() + xs.sortedDescending()
inline fun <T : Comparable<T>> orderedArray(a: Array<T>): Array<T> { val b = a.sortedArray(); b.sortDescending(); return b }
fun main() {
    run {
        val nan = Double.NaN; val z = 0.0; val o = 1.0
        for (xs in listOf(listOf(o, nan, -z, 2.0, z), listOf(z, -z), listOf(-z, z), listOf(nan, o), listOf(o + 2.0, o))) {
            val a = xs.toTypedArray(); val p = xs.toDoubleArray(); val q = xs.asSequence(); val m = xs.toMutableList(); val i: Iterable<Double> = xs; val c: Collection<Double> = xs
            println("sorted ${xs.sorted()} ${a.sorted()} ${p.sorted()} ${q.sorted().toList()} ${i.sorted()} ${c.sorted()}")
            println("sortedD ${xs.sortedDescending()} ${a.sortedDescending()} ${p.sortedDescending()} ${q.sortedDescending().toList()} ${i.sortedDescending()}")
            println("sort ${a.copyOf().also { it.sort() }.toList()} ${p.copyOf().also { it.sort() }.toList()} ${xs.toMutableList().also { it.sort() }}")
            println("sortD ${a.copyOf().also { it.sortDescending() }.toList()} ${p.copyOf().also { it.sortDescending() }.toList()} ${xs.toMutableList().also { it.sortDescending() }}")
            println("sortedArray ${a.sortedArray().toList()} ${p.sortedArray().toList()} ${a.sortedArrayDescending().toList()} ${p.sortedArrayDescending().toList()}")
            println("min ${xs.min()} ${a.min()} ${p.min()} ${q.min()} ${i.min()} ${m.min()} ${xs.minOrNull()} ${a.minOrNull()} ${p.minOrNull()} ${q.minOrNull()} ${i.minOrNull()}")
            println("max ${xs.max()} ${a.max()} ${p.max()} ${q.max()} ${i.max()} ${m.max()} ${xs.maxOrNull()} ${a.maxOrNull()} ${p.maxOrNull()} ${q.maxOrNull()} ${i.maxOrNull()}")
            println("by ${xs.sortedBy { it }} ${a.sortedBy { it }} ${p.sortedBy { it }} ${q.sortedBy { it }.toList()} ${q.sortedByDescending { it }.toList()} ${a.sortedByDescending { it }}")
            println("minBy ${xs.minBy { it }} ${a.minBy { it }} ${p.minBy { it }} ${q.minBy { it }} ${i.minBy { it }} ${q.minByOrNull { it }} ${p.minByOrNull { it }}")
            println("maxBy ${xs.maxBy { it }} ${a.maxBy { it }} ${p.maxBy { it }} ${q.maxBy { it }} ${i.maxBy { it }} ${q.maxByOrNull { it }} ${p.maxByOrNull { it }}")
            println("set ${setOf(z, o).sorted()} ${setOf(z, o).toList().sortedDescending()} ${smallest(xs)} ${ordered(xs)} ${orderedInline(xs)} ${orderedArray(a).toList()}")
        }
    }
    run {
        val nan = Float.NaN; val z = 0f; val o = 1f
        for (xs in listOf(listOf(o, nan, -z, 2f, z), listOf(z, -z), listOf(-z, z), listOf(nan, o), listOf(o + 2f, o))) {
            val a = xs.toTypedArray(); val p = xs.toFloatArray(); val q = xs.asSequence(); val m = xs.toMutableList(); val i: Iterable<Float> = xs; val c: Collection<Float> = xs
            println("sorted ${xs.sorted()} ${a.sorted()} ${p.sorted()} ${q.sorted().toList()} ${i.sorted()} ${c.sorted()}")
            println("sortedD ${xs.sortedDescending()} ${a.sortedDescending()} ${p.sortedDescending()} ${q.sortedDescending().toList()} ${i.sortedDescending()}")
            println("sort ${a.copyOf().also { it.sort() }.toList()} ${p.copyOf().also { it.sort() }.toList()} ${xs.toMutableList().also { it.sort() }}")
            println("sortD ${a.copyOf().also { it.sortDescending() }.toList()} ${p.copyOf().also { it.sortDescending() }.toList()} ${xs.toMutableList().also { it.sortDescending() }}")
            println("sortedArray ${a.sortedArray().toList()} ${p.sortedArray().toList()} ${a.sortedArrayDescending().toList()} ${p.sortedArrayDescending().toList()}")
            println("min ${xs.min()} ${a.min()} ${p.min()} ${q.min()} ${i.min()} ${m.min()} ${xs.minOrNull()} ${a.minOrNull()} ${p.minOrNull()} ${q.minOrNull()} ${i.minOrNull()}")
            println("max ${xs.max()} ${a.max()} ${p.max()} ${q.max()} ${i.max()} ${m.max()} ${xs.maxOrNull()} ${a.maxOrNull()} ${p.maxOrNull()} ${q.maxOrNull()} ${i.maxOrNull()}")
            println("by ${xs.sortedBy { it }} ${a.sortedBy { it }} ${p.sortedBy { it }} ${q.sortedBy { it }.toList()} ${q.sortedByDescending { it }.toList()} ${a.sortedByDescending { it }}")
            println("minBy ${xs.minBy { it }} ${a.minBy { it }} ${p.minBy { it }} ${q.minBy { it }} ${i.minBy { it }} ${q.minByOrNull { it }} ${p.minByOrNull { it }}")
            println("maxBy ${xs.maxBy { it }} ${a.maxBy { it }} ${p.maxBy { it }} ${q.maxBy { it }} ${i.maxBy { it }} ${q.maxByOrNull { it }} ${p.maxByOrNull { it }}")
            println("set ${setOf(z, o).sorted()} ${setOf(z, o).toList().sortedDescending()} ${smallest(xs)} ${ordered(xs)} ${orderedInline(xs)} ${orderedArray(a).toList()}")
        }
    }
    println("${listOf(3, 1).sorted()} ${arrayOf("b", "a").sorted()} ${intArrayOf(2, 1).min()} ${sequenceOf('b', 'a').max()}")
    for (f in listOf<() -> Any>({ doubleArrayOf().min() }, { arrayOf<Double>().max() }, { floatArrayOf().max() }, { sequenceOf<Double>().min() }))
        try { println(f()) } catch (e: NoSuchElementException) { println("empty") }
}
