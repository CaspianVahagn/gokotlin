class Tag(val name: String)

class Version(val major: Int, val minor: Int) : Comparable<Version> {
    override fun compareTo(other: Version): Int = if (major != other.major) major - other.major else minor - other.minor
    override fun toString(): String = "v" + major + "." + minor
}

fun <T, R> mapIt(xs: List<T>, f: (T) -> R): List<R> = xs.map(f)

fun <T> keep(xs: List<T>, p: (T) -> Boolean): List<T> = xs.filter(p)

fun <T> lastOrNullOf(xs: List<T>): T? = xs.lastOrNull()

fun <T : Comparable<T>> sortedCopy(xs: List<T>): List<T> = xs.sorted()

fun <T : Comparable<T>> biggest(xs: List<T>): T = xs.max()

fun <T : Comparable<T>> smallestOrNull(xs: List<T>): T? = xs.minOrNull()

fun <T, K : Comparable<K>> sortKey(xs: List<T>, f: (T) -> K): List<T> = xs.sortedBy(f)

fun <T, R> total(xs: List<T>, init: R, f: (R, T) -> R): R = xs.fold(init, f)

fun <T> firstMatch(xs: List<T>, p: (T) -> Boolean): T? = xs.firstOrNull(p)

fun <T> allSame(xs: List<T>): Boolean = xs.all { it == xs[0] }

fun <A, B> zipped(a: List<A>, b: List<B>): List<Pair<A, B>> = a.zip(b)

fun <T> tail(xs: List<T>): List<T> = xs.drop(1)

fun <T : Any> nonNull(xs: List<T?>): List<T> = xs.filterNotNull()

fun <T> flat(xs: List<List<T>>): List<T> = xs.flatten()

fun <T> backwards(xs: List<T>): List<T> = xs.reversed()

fun <T> sizeAfter(xs: List<T>, x: T): Int = (xs + x).size

fun <T> collect(a: T, b: T): List<T> = buildList {
    add(a)
    add(b)
}

inline fun <T> twice(x: T): List<T> {
    val r = mutableListOf<T>()
    r.add(x)
    r.add(x)
    return r
}

fun <T> twiceOf(x: T): List<T> = twice(x)

fun main() {
    println(mapIt(listOf(1, 2, 3)) { it * 2 }.joinToString(","))
    println(mapIt(listOf("a", "bb")) { it.length }.joinToString(","))
    println(keep(listOf(1, 2, 3, 4)) { it % 2 == 0 }.joinToString(","))
    println(lastOrNullOf(listOf(Tag("x"), Tag("y")))?.name)
    println(lastOrNullOf(emptyList<Tag>())?.name)
    println(sortedCopy(listOf(3, 1, 2)).joinToString(","))
    println(sortedCopy(listOf("b", "a")).joinToString(","))
    println(sortedCopy(listOf(Version(1, 10), Version(1, 2), Version(0, 9))).joinToString(","))
    println(biggest(listOf(4, 9, 2)))
    println(biggest(listOf("pear", "apple")))
    println(biggest(listOf(Version(1, 10), Version(1, 2))))
    println(smallestOrNull(listOf(Version(1, 10), Version(1, 2))))
    println(smallestOrNull(emptyList<Version>()))
    println(sortKey(listOf("ccc", "a", "bb")) { it.length }.joinToString(","))
    println(sortKey(listOf(Tag("b"), Tag("a"))) { it.name }.map { it.name }.joinToString(","))
    println(total(listOf(1, 2, 3), "") { acc, x -> acc + x })
    println(firstMatch(listOf(Tag("p"), Tag("q"))) { it.name == "q" }?.name)
    println(allSame(listOf(1, 1, 1)))
    println(allSame(listOf("a", "b")))
    println(zipped(listOf(1, 2), listOf("a", "b")).map { "${it.first}${it.second}" }.joinToString(","))
    println(tail(listOf(1, 2, 3)).joinToString(","))
    println(nonNull(listOf(Tag("n"), null)).size)
    println(flat(listOf(listOf(1), listOf(2, 3))).joinToString(","))
    println(backwards(listOf("x", "y")).joinToString(","))
    println(sizeAfter(listOf(1, 2), 3))
    println(collect("p", "q").joinToString(","))
    println(twice(7).joinToString(","))
    println(twiceOf("z").joinToString(","))
}
