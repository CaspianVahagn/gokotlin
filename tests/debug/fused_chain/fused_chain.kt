data class Book(val title: String, val pages: Int)

fun longTitles(books: List<Book>): List<String> {
    val titles = books
        .filter { it.pages > 300 }
        .map { it.title.uppercase() }
    return titles
}

fun main() {
    val books = listOf(Book("Go", 180), Book("Dune", 412), Book("SICP", 657))
    println(longTitles(books))
}
