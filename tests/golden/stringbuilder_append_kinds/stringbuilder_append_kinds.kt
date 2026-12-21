// P-432: every StringBuilder.append overload writes the text of Kotlin's toString(); the results chain.
fun main() {
    val sb = StringBuilder()
    sb.append(42L).append(' ')
    sb.append(1.0).append(' ')
    sb.append(Double.NaN).append(' ')
    sb.append(1.0E10).append(' ')
    val f: Float = 1.5f
    sb.append(f).append(' ')
    sb.append(true).append(' ')
    sb.append(7).append(' ')
    val nothing: Any? = null
    sb.append(nothing).append(' ')
    val list: Any? = listOf(1, 2)
    sb.append(list).append(' ')
    val missing: String? = null
    sb.append(missing).append(' ')
    sb.append("end")
    println(sb.toString())
    println(sb.length)
}
