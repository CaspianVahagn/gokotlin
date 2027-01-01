// P-879: the ways out that the messages of top_level_reads_itself_unsupported name.
val names: List<String>? = load()
fun load(): List<String>? = if (names == null) listOf("a") else names

val text: String? = more()
fun more(): String = "x" + text

val down: (Int) -> Int = { if (it == 0) 0 else 1 + again(it - 1) }
fun again(n: Int): Int = down(n)

enum class Level(private val k: Int) {
    LOW(2),
    HIGH(3);

    val n: Int get() = down(k)
}

fun main() {
    println(names)
    println(text)
    println(Level.LOW.n)
}
