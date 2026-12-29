// P-815: `withIndex()` of a list is a view that reads the list when it is walked: a write during the walk, or after the view was made, is seen
class Box(val items: MutableList<Int>)

fun three() = mutableListOf(1, 2, 3)

fun bump(xs: MutableList<Int>) {
    xs[2] = 33
}

fun values(view: Iterable<IndexedValue<Int>>): List<Int> {
    val result = mutableListOf<Int>()
    for (e in view) result += e.value
    return result
}

fun written(view: Iterable<IndexedValue<Int>>, xs: MutableList<Int>): String {
    xs[0] = 70
    return view.joinToString { "${it.index}:${it.value}" }
}

fun writes() {
    val a = three()
    println(a.withIndex().map { (i, x) -> if (i < 2) a[i + 1] = 50; x })
    val b = three()
    println(b.withIndex().fold(run { b[0] = 9; 0 }) { sum, (_, x) -> sum + x })
    val c = three()
    println(c.withIndex().filter { (i, x) -> if (i < 2) c[i + 1] = 50; x > 1 }.map { it.value })
    val d = three()
    println(d.withIndex().filter { true }.map { (i, x) -> d[2] = 99; x + i })
    val e = three()
    println(e.withIndex().map { (i, x) -> if (i == 0) bump(e); x })
    val box = Box(three())
    println(box.items.withIndex().flatMap { (i, x) -> if (i == 0) bump(box.items); listOf(x, i) })
    val f = three()
    println(written(f.withIndex(), f))
}

fun stored() {
    val a = three()
    val view = a.withIndex()
    val before = view.map { it.value }
    a[1] = 40
    a += 4
    println(before + view.map { it.value })
    for ((i, x) in view) print("$i$x ")
    println()

    val b = mutableListOf(1)
    val passed = b.withIndex()
    b += 2
    b += 3
    println(values(passed))
    println(passed == passed)
    println(b.withIndex() == b.withIndex())

    var c = three()
    val old = c.withIndex()
    c = mutableListOf(7)
    println(old.count() + c.size)
}

/** The Go of a walk stays the plain `range`. */
fun walks(xs: List<Int>, none: List<Int>?): Int {
    var sum = 0
    for ((i, x) in xs.withIndex()) sum += i * x
    xs.withIndex().forEach { (i, x) -> sum += i + x }
    val view = xs.withIndex()
    for ((i, x) in view) sum += i - x
    sum += view.maxOf { it.value }
    sum += none?.withIndex()?.sumOf { (i, x) -> i + x } ?: 1
    for ((i, c) in "xy".withIndex()) if (c == 'y') sum += i
    return sum
}

fun others() {
    val seen = mutableListOf<Int>()
    println(three().withIndex().last { seen += it.value; it.value < 3 })
    println(seen)
    println(listOf(4, 5, 6).withIndex().zip(listOf("a", "b")) { (i, x), s -> "$s$i$x" })
    println(listOf(4).withIndex().zip(listOf<Int>()))
    println(three().withIndex().toList() == three().withIndex().toList())
    println(three().withIndex().sortedByDescending { it.value }.map { it.index })
}

fun main() {
    writes()
    stored()
    println(walks(listOf(3, 4), null))
    println(walks(listOf(3, 4), listOf(5, 6)))
    others()
}
