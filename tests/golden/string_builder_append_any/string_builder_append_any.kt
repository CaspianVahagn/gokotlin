// P-571: StringBuilder.append(Any?) of a value that Go's fmt prints as Kotlin does (an enum, a Short, an exception, ...): the builder takes its text
enum class Color { RED, GREEN }

data class P(val x: Int)

fun main() {
    val sb = StringBuilder()
    val small: Short = 5
    val tiny: Byte = 6
    val none: Color? = null
    val some: Color? = Color.GREEN
    sb.append(Color.RED).append(' ').append(small).append(' ').append(tiny).append(' ').append(7u).append(' ').append(none).append(' ').append(some)
    sb.appendLine()
    sb.append(IllegalStateException("bad")).append(' ').append(P(1)).append(' ').append(1 to "a").append(' ').append(listOf(1, 2)).append(' ').append(null as String?)
    sb.appendLine()
    sb.append(listOf("a").withIndex().toList()[0])
    sb.append(mapOf(1 to 2).entries.toList()[0])
    sb.appendLine(Color.GREEN)
    sb.insert(0, Color.RED)
    println(sb)
}
