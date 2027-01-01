// P-875: a companion whose initialisers cannot throw is made of package variables, which are read without a check
enum class Mode { ON, OFF }
class Harmless {
    companion object {
        const val LIMIT = 16
        val names = listOf("a", "b")
        val sizes = mapOf("a" to 1, "b" to 2)
        val kinds = setOf(1, 2)
        val seen = mutableListOf<String>()
        val cache = mutableMapOf<String, Int>()
        val linked = linkedMapOf<String, Int>()
        val word = Regex("[a-z]+")
        val parts = "a,b".split(",")
        val half = 1.0 / 16
        val big = 1L shl 40
        val pair = "x" to Mode.OFF
        val table = IntArray(16)
        val flags = BooleanArray(4) { it > 1 }
        val squares = List(4) { it * it }
        val doubled = listOf(1, 2, 3).map { it * 2 }
        val even = listOf(1, 2, 3, 4).filter { it % 2 == 0 }
        val parse: (String) -> Int = { it.toInt() }
        val text = StringBuilder("sb")
        val opt: Int? = "12".toIntOrNull()
        val joined = listOf("p", "q").joinToString("-")
        val order = compareBy<String> { it.length }
        val error = IllegalStateException("made, not thrown")
        val deque = ArrayDeque<Int>()
        val sorted = listOf(3, 1, 2).sorted()
        val seq = sequenceOf(1, 2).map { it + 1 }
        val sum = listOf(4, 5).sum()
        val upper = "abc".map { it.uppercaseChar() }
        val dq = "%d".length
        val rep = "ab".repeat(2)
        val byte = 200.toByte()
        val buf = CharArray(3)
        val grid = Array(2) { IntArray(3) }
    }
}
class Table { companion object {
    private val lower = BooleanArray(256).also { t -> for (c in 'a'..'z') t[c.code] = true }
    val digits = IntArray(128).apply { for (i in 0 until 10) this[48 + i] = i }
    fun isLower(c: Char) = lower[c.code and 255]
} }
fun main() {
    println("start")
    println(Harmless.names); println(Harmless.sizes["b"]); println(Harmless.kinds.size); Harmless.seen += "s"; println(Harmless.seen)
    Harmless.cache["k"] = 1; println(Harmless.cache); println(Harmless.linked.size); println(Harmless.word.matches("abc")); println(Harmless.parts)
    println(Harmless.half); println(Harmless.big); println(Harmless.pair)
    println(Harmless.table.size); println(Harmless.flags.toList()); println(Harmless.squares); println(Harmless.doubled); println(Harmless.even)
    println(Harmless.parse("5")); println(Harmless.text.toString()); println(Harmless.opt); println(Harmless.joined); println(listOf("bb", "a").sortedWith(Harmless.order))
    println(Harmless.error.message); println(Harmless.deque.size); println(Harmless.sorted); println(Harmless.seq.toList()); println(Harmless.sum)
    println(Harmless.upper); println(Harmless.dq); println(Harmless.rep); println(Harmless.byte); println(Harmless.buf.size); println(Harmless.grid.size)
    println(Table.isLower('c')); println(Table.digits[53])
}
