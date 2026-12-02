// Q82: append / appendLine return the builder, so calls chain.
fun row(name: String, n: Int): String {
    val sb = StringBuilder()
    sb.append(name).append(": ").append(n).append('!')
    return sb.toString()
}

fun joined(parts: List<String>): String {
    val sb = StringBuilder()
    for (p in parts) {
        sb.append(p).append(',')
    }
    return sb.toString()
}

fun main() {
    println(row("a", 1))
    println(joined(listOf("x", "y")))
    val text = StringBuilder().append("fresh").append(' ').append("builder").toString()
    println(text)
    val sb = StringBuilder()
    val same = sb.append("one")
    same.appendLine("!").appendLine()
    print(sb.toString())
    println(buildString { append("k=").append(7).appendLine() }.length)
}
