package chains

data class Book(val title: String, val pages: Int, val year: Int)

fun books(n: Int): List<Book> {
    val result = mutableListOf<Book>()
    for (i in 0 until n) {
        result.add(Book("t$i", (i * 37) % 1000, 1900 + i % 120))
    }
    return result
}

/** filter + map into a list (the landing-page example). */
fun filterMap(books: List<Book>): List<String> =
    books.filter { it.pages > 300 }.map { it.title }

/** map then filter on the mapped value. */
fun mapFilter(books: List<Book>): List<Int> =
    books.map { it.pages * 2 }.filter { it % 3 == 0 }

/** four stages. */
fun fourStages(books: List<Book>): List<Int> =
    books.filter { it.year > 1950 }.map { it.pages }.filter { it > 100 }.map { it + 1 }

/** filter + map + sum terminal. */
fun filterMapSum(books: List<Book>): Int =
    books.filter { it.pages > 300 }.map { it.pages }.sum()

/** filter + count terminal. */
fun filterCount(books: List<Book>): Int =
    books.filter { it.year % 2 == 0 }.count()

/** map + reduce. */
fun mapReduce(books: List<Book>): Int =
    books.map { it.pages }.reduce { acc, p -> acc + p }

/** filter + fold. */
fun filterFold(books: List<Book>): Int =
    books.filter { it.pages > 500 }.fold(0) { acc, b -> acc + b.year }

/** map + filter + firstOrNull: Kotlin builds both lists before taking the first. */
fun mapFirst(books: List<Book>): Int? =
    books.map { it.pages + it.year }.filter { it > 2800 }.firstOrNull()

/** filter + take(10). */
fun filterTake(books: List<Book>): List<Book> =
    books.filter { it.pages > 900 }.take(10)

/** filter + sumOf. */
fun filterSumOf(books: List<Book>): Int =
    books.filter { it.year < 1960 }.sumOf { it.pages }

/** effectful-free mapNotNull + map. */
fun mapNotNullMap(books: List<Book>): List<Int> =
    books.mapNotNull { if (it.pages > 400) it.year else null }.map { it - 1900 }

/** barrier: filter + sortedBy + map. */
fun filterSortedMap(books: List<Book>): List<String> =
    books.filter { it.pages > 700 }.sortedBy { it.pages }.map { it.title }
