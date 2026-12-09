// P-142: chains whose lambdas pass the effect gate are one loop per segment.
data class Book(val title: String, val pages: Int, val year: Int)

sealed interface Shape
data class Circle(val r: Int) : Shape
data class Square(val side: Int) : Shape

// filter + map: one loop, the list is the function's result
fun titles(books: List<Book>): List<String> = books.filter { it.pages > 300 }.map { it.title }

// map + map: the second value is a new local (`it_1`)
fun doubledPlusOne(xs: List<Int>): List<Int> = xs.map { it * 2 }.map { it + 1 }.filter { it > 4 }

// mapNotNull over a nullable Int result, then filter on the unboxed value
fun parsed(words: List<String>): List<Int> = words.mapNotNull { it.toIntOrNull() }.filter { it > 0 }

// filterNotNull on Int? then map
fun tens(xs: List<Int?>): List<Int> = xs.filterNotNull().map { it * 10 }

// filterIsInstance + map
fun radii(shapes: List<Shape>): List<Int> = shapes.filterIsInstance<Circle>().map { it.r }

// take(n): an early exit
fun firstLong(books: List<Book>, n: Int): List<String> = books.filter { it.pages > 100 }.take(n).map { it.title }

// mapIndexed after a filter: the index counts the elements that reach it
fun indexed(books: List<Book>): List<String> = books.filter { it.year > 1990 }.mapIndexed { i, b -> "$i:${b.title}" }

// terminals: no list at all
fun countLong(books: List<Book>): Int = books.filter { it.pages > 300 }.count()
fun countRecent(books: List<Book>): Int = books.map { it.year }.count { it >= 2000 }
fun pagesOfLong(books: List<Book>): Int = books.filter { it.pages > 300 }.sumOf { it.pages }
fun firstRecent(books: List<Book>): String = books.filter { it.year > 2000 }.map { it.title }.first()
fun firstHuge(books: List<Book>): Int = books.map { it.pages }.first { it > 1000 }
fun anyOld(books: List<Book>): Boolean = books.map { it.year }.any { it < 1950 }
fun allShort(books: List<Book>): Boolean = books.map { it.pages }.all { it < 2000 }
fun noneEmpty(books: List<Book>): Boolean = books.map { it.title }.none { it.isEmpty() }
fun joined(books: List<Book>): String = books.filter { it.pages > 300 }.joinToString { it.title }
fun joinedNumbers(xs: List<Int>): String = xs.filter { it % 2 == 1 }.joinToString(separator = "-", prefix = "[", postfix = "]")
fun total(xs: List<Int>): Int = xs.filter { it > 0 }.sum()
fun totalLong(xs: List<Int>): Long = xs.map { it.toLong() * 1000000000L }.sum()
fun folded(books: List<Book>): Int = books.filter { it.pages > 300 }.fold(0) { acc, b -> acc + b.year }
fun reduced(books: List<Book>): Int = books.map { it.pages }.reduce { acc, p -> acc + p }
fun firstBig(xs: List<Int>): Int? = xs.map { it * 3 }.firstOrNull { it > 10 }
fun found(books: List<Book>): Book? = books.filter { it.pages > 300 }.find { it.year == 2017 }
fun firstOfNone(xs: List<Int>): Int? = xs.filter { it > 100 }.firstOrNull()
fun squaresEven(): List<Int> = (1..10).map { it * it }.filter { it % 2 == 0 }
fun residues(xs: List<Int>): Set<Int> = xs.map { it % 3 }.toSet()
fun byTitle(books: List<Book>): Map<String, Int> = books.filter { it.pages > 0 }.associate { it.title to it.year }
fun byDecade(books: List<Book>): Map<Int, List<String>> = books.map { it.title }.groupBy { it.length }
fun small(xs: List<Int>): List<Int> = xs.map { it * 2 }.takeWhile { it < 7 }
fun notTwo(xs: List<Int>): List<Int> = xs.filterNot { it == 2 }.map { it * 10 }

// a barrier (sorted) between two fused segments
fun sortedTitles(books: List<Book>): List<String> =
    books.filter { it.pages > 100 }.map { it.title }.sorted().map { it.uppercase() }.filter { it.length > 2 }

// names: the loop must not shadow a variable its lambdas read
fun capture(xs: List<Int>): List<Int> {
    val it_1 = 7
    return xs.map { it * 2 }.filter { it < it_1 }
}

fun outer(xs: List<Int>): List<Int> {
    val x = 3
    return xs.map { x -> x * 2 }.filter { it > x }
}

// a chain inside the lambda of a stdlib call
fun nested(xs: List<Int>, ys: List<Int>): List<List<Int>> = ys.map { y -> xs.map { it + y }.filter { it > y } }

// sources other than a list: ranges (a counting loop), a set; a method reading the receiver's properties
fun ranges(n: Int): List<Int> = (0 until n).map { it * 3 }.filter { it % 2 == 0 }
fun down(): List<Int> = (10 downTo 1 step 3).map { it + 1 }.filter { it > 2 }
fun fromSet(): List<Int> = setOf(3, 1, 2).filter { it > 1 }.map { it * 10 }.sorted()
class Shelf(val books: List<String>, val min: Int) {
    fun long(): List<Int> = books.map { it.length }.filter { it >= min }
}

// a floating division passes the gate; joinToString("") needs no flag; onEach { } has nothing to run; a var read is fine
fun halves(xs: List<Int>): Double = xs.map { it / 2.0 }.sumOf { it * 2 }
fun chars(s: List<Char>): String = s.filter { it != 'x' }.joinToString("")
fun stepped(xs: List<Int>): List<Int> = xs.onEach { }.map { it + 1 }.filter { it > 0 }
fun strings(xs: List<Any?>): Int = xs.filterIsInstance<String>().count()
fun scaled(xs: List<Int>): List<Int> {
    var k = 1
    k += 1
    return xs.map { it * k }.filter { it > k }
}

// P-143 (G1): withIndex() is a stage: a counter of the elements that reach it, no IndexedValue unless a stage uses it as a whole
fun indexed1(xs: List<String>): List<String> = xs.withIndex().map { it.index.toString() + it.value }
fun indexed2(xs: List<String>): List<String> = xs.filter { it != "b" }.withIndex().map { (i, x) -> "$i$x" }
fun indexed3(xs: List<String>): List<IndexedValue<String>> = xs.filter { it != "b" }.withIndex().filter { it.index % 2 == 0 }
fun indexed4(xs: List<Int>): Int = xs.filter { it > 1 }.withIndex().sumOf { (i, x) -> i * x }
fun indexed5(xs: List<String>): IndexedValue<String> = xs.withIndex().first { it.value.length > 1 }
fun indexed6(xs: List<String>): List<String> = xs.withIndex().take(2).map { (i, x) -> "$i$x" }
fun indexed7(xs: List<String>): List<String> = xs.withIndex().mapIndexed { k, iv -> "$k${iv.index}${iv.value}" }

// G2: if / when statements and vars of the lambda's own
fun doubledOld(books: List<Book>): List<String> = books.filter {
    var n = it.pages
    if (it.year < 2000) n = n * 2
    n > 500
}.map { it.title }
fun scores(books: List<Book>): List<Int> = books.map {
    var score = 0
    when {
        it.pages > 400 -> score += 2
        it.pages > 200 -> score += 1
    }
    if (it.year > 2010) { score++ }
    score
}.filter { it > 0 }

// G4: the property initializers and init blocks of a class run in its constructor
class Library(val books: List<Book>) {
    val longTitles = books.filter { it.pages > 300 }.map { it.title }
    var recent = 0
    init {
        recent = books.filter { it.year > 1990 }.count()
    }
    val pages = books.map { it.pages }.sum()
}

// G7: a separator that is no constant is evaluated once
fun joinedWith(books: List<Book>, sep: String): String =
    books.filter { it.pages > 100 }.joinToString(sep + sep, prefix = "<" + sep, postfix = sep + ">") { it.title }

// R1: after a barrier the next loop ranges over the barrier's list
fun topTitles(books: List<Book>): List<String> = books.filter { it.pages > 100 }.map { it.title to it.year }.sortedByDescending { it.second }.map { it.first }.take(2)

// R2: mapNotNull { it } copies nothing
fun present(xs: List<Int?>): List<Int> = xs.mapNotNull { it }.map { it * 9 / 10 }

// R3: take(n) stops with the n-th element; two takes; a count after take
fun firstThree(books: List<Book>): List<String> = books.filter { it.pages > 100 }.map { it.title }.take(3)
fun twoTakes(xs: List<Int>, a: Int, b: Int): List<Int> = xs.map { it * 2 }.take(a).filter { it > 2 }.take(b)
fun takeCount(xs: List<Int>, n: Int): Int = xs.map { it + 1 }.take(n).count()

// R4: a lone find / firstOrNull is the fused terminal's loop
fun firstThick(books: List<Book>): String? = books.find { it.pages > 1000 }?.title
fun firstClassic(books: List<Book>): Book? = books.firstOrNull { it.year < 1970 }

fun main() {
    val books = listOf(Book("Go", 180, 2015), Book("Kotlin in Action", 360, 2017), Book("Compilers", 1009, 1986), Book("SICP", 657, 1985), Book("Dune", 412, 1965))
    println(titles(books))
    println(titles(emptyList()))
    println(doubledPlusOne(listOf(1, 2, 3)))
    println(parsed(listOf("1", "x", "-4", "30")))
    println(tens(listOf(1, null, 3)))
    println(radii(listOf(Circle(1), Square(2), Circle(3))))
    println(firstLong(books, 2))
    println(firstLong(books, 0))
    println(firstLong(books, -1))
    println(indexed(books))
    println(countLong(books))
    println(countRecent(books))
    println(pagesOfLong(books))
    println(firstRecent(books))
    println(firstHuge(books))
    println(anyOld(books))
    println(allShort(books))
    println(noneEmpty(books))
    println(joined(books))
    println(joinedNumbers(listOf(1, 2, 3, 5)))
    println(total(listOf(-1, 2, 3)))
    println(totalLong(listOf(3, 4)))
    println(folded(books))
    println(reduced(books))
    println(firstBig(listOf(1, 4, 5)))
    println(firstBig(listOf(1, 2)))
    println(found(books)?.title)
    println(firstOfNone(listOf(1, 2)))
    println(squaresEven())
    println(residues(listOf(1, 2, 3, 4, 5, 6)))
    println(byTitle(books))
    println(byDecade(books))
    println(small(listOf(1, 2, 3, 4, 1)))
    println(notTwo(listOf(1, 2, 3)))
    println(sortedTitles(books))
    println(capture(listOf(1, 3, 5)))
    println(outer(listOf(1, 2, 3)))
    println(nested(listOf(1, 2, 3), listOf(2, 3)))
    try {
        println(listOf(1, 2).filter { it > 5 }.first())
    } catch (e: NoSuchElementException) {
        println("first: ${e.message}")
    }
    try {
        println(listOf(1, 2).map { it * 2 }.first { it > 5 })
    } catch (e: NoSuchElementException) {
        println("first { }: ${e.message}")
    }
    try {
        println(emptyList<Int>().map { it * 2 }.reduce { a, c -> a + c })
    } catch (e: UnsupportedOperationException) {
        println("reduce: ${e.message}")
    }
    // a terminal with effects is not fused: the stages make their list first, as in Kotlin
    val seen = mutableListOf<Int>()
    listOf(1, 1, 2).map { it * 1 }.filter { it !in seen }.forEach { seen.add(it) }
    println(seen)
    println(ranges(5))
    println(ranges(0))
    println(down())
    println(fromSet())
    println(Shelf(listOf("ab", "abcd", "abcdef"), 3).long())
    println(halves(listOf(1, 3)))
    println(chars(listOf('a', 'x', 'b')))
    println(stepped(listOf(1, -5)))
    println(strings(listOf("a", null, 1, "b")))
    println(scaled(listOf(1, 2, 3)))
    val letters = listOf("a", "b", "cc", "d")
    println(indexed1(letters)); println(indexed2(letters)); println(indexed3(letters).map { "${it.index}:${it.value}" }); println(indexed4(listOf(1, 2, 3, 4)))
    println(indexed5(letters).let { "${it.index}:${it.value}" }); println(indexed6(letters)); println(indexed7(letters))
    println(doubledOld(books)); println(scores(books))
    val library = Library(books)
    println(library.longTitles); println(library.recent); println(library.pages)
    println(joinedWith(books, ";")); println(joinedWith(emptyList(), ","))
    println(topTitles(books)); println(present(listOf(100, null, 50)))
    println(firstThree(books)); println(twoTakes(listOf(1, 2, 3, 4, 5, 6, 7), 5, 2)); println(twoTakes(listOf(1, 2, 3), 0, 2)); println(twoTakes(listOf(1, 2, 3), 3, -1))
    println(takeCount(listOf(1, 2, 3), 2)); println(takeCount(listOf(1, 2, 3), 0)); println(takeCount(listOf(1, 2, 3), 7))
    println(firstThick(books)); println(firstThick(emptyList())); println(firstClassic(books))
}
