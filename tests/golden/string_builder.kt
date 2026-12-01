fun describe(n: Int): String {
    return buildString {
        append("n=")
        append(n)
        appendLine()
        append('!')
    }
}

fun main() {
    println(describe(3))
    val sb = StringBuilder()
    sb.append("a")
    sb.append("b")
    println(sb.toString())
}
