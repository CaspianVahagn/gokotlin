@file:OptIn(ExperimentalStdlibApi::class)

// P-860: a list without elements is a `List<Double>` and a `List<Float>` at once; `sorted()` and its siblings resolve as on the JVM
fun nothing(): List<Nothing> = emptyList()

fun t(name: String, f: () -> Any?) = println("$name: " + try { f().toString() } catch (e: NoSuchElementException) { "no element" } catch (e: NotImplementedError) { "todo" })

fun main() {
    println(listOf(1, 2).mapNotNull { null }.sorted())
    val e = listOf(1, 2).mapNotNull { println("at $it"); null }
    t("list") { "${e.sorted()}${e.sortedDescending()}${nothing().sorted()}${emptyList<Nothing>().sortedDescending()}" }
    t("chain") { "${e.sorted().sorted()}${e.sorted().size}${e.sorted().firstOrNull()}${e.distinct().sorted()}${e.sorted() + 1.5}" }
    t("collection") { val c: Collection<Nothing> = e; val i: Iterable<Nothing> = e; "${c.sorted()}${c.sortedDescending()}${i.sorted()}${i.sortedDescending()}" }
    t("set") { "${e.toSet().sorted()}${e.toSet().sortedDescending()}${emptySet<Nothing>().sorted()}" }
    t("sequence") { "${sequenceOf(1).mapNotNull { println("seq $it"); null }.sorted().toList()}${emptySequence<Nothing>().sortedDescending().toList()}" }
    t("mutable") { val m = e.toMutableList(); m.apply { sort() }.apply { sortDescending() } }
    t("as another list") { val xs: List<Int> = e.sorted(); val ds: List<Double> = e.sortedDescending(); "$xs$ds" }
    t("search") { e.binarySearch(TODO()) }
    t("comparator") { "${e.sortedWith(naturalOrder())}${e.sortedBy { 1 }}${e.sortedByDescending { 1.5 }}" }
    t("aggregates") { "${e.maxOfOrNull { 1.0 }}${e.minOfOrNull { 1 }}${e.sumOf { 1.5 }}${e.maxWithOrNull(naturalOrder())}" }
    t("all equal") { "${e.allEqual()}${e.toSet().allEqual()}${sequenceOf(1).mapNotNull { println("seq $it"); null }.allEqual()}${listOf(0.0, -0.0).allEqual()}${listOf(Float.NaN, Float.NaN).allEqual()}" }
    t("none") { e.maxOf { 1.0 } }
    // Double and Float keep their order: NaN is the largest, -0.0 is less than 0.0
    val d = listOf(2.0, Double.NaN, 0.0, -0.0)
    val f = listOf(2f, Float.NaN, 0f, -0f)
    t("double") { "${d.sorted()}${d.sortedDescending()}${d.toSet().sorted()}${d.max()}${d.min()}${d.sorted().binarySearch(Double.NaN)}" }
    t("float") { "${f.sorted()}${f.sortedDescending()}${f.toSet().sorted()}${f.max()}${f.min()}${f.sorted().binarySearch(Float.NaN)}" }
    t("sequence of double") { "${d.asSequence().sorted().toList()}${d.asSequence().sortedDescending().toList()}" }
    t("empty double") { "${emptyList<Double>().sorted()}${listOf(1.5).filter { false }.sortedDescending()}" }
}
