// P-879: where Go has another value than the null of the JVM, and where an enum reads such a property at program start.
val names: List<String> = load()
fun load(): List<String> = if (names.isEmpty()) listOf("a") else names

val text: String = more()
fun more(): String = "x" + text

val down: (Int) -> Int = { if (it == 0) 0 else 1 + again(it - 1) }
fun again(n: Int): Int = down(n)

enum class Level(val n: Int) {
    LOW(down(2)),
    HIGH(3);
}

fun main() {
    println(names)
    println(text)
    println(Level.LOW.n)
}
