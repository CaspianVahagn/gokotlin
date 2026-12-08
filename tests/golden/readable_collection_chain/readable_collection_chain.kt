class Book(val title: String, val pages: Int)

fun main() {
    val books = listOf(Book("Go", 180), Book("Kotlin in Action", 360), Book("Compilers", 1009))
    val titles = books.filter { it.pages > 300 }.map { it.title }
    println(titles)
}
