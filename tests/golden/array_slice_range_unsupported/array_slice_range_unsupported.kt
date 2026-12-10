// P-146 (Q493): slice() takes a range written at the call; a range in a variable is a diagnostic
fun main() {
    val a = intArrayOf(1, 2, 3)
    val r = 0..1
    println(a.slice(r))
}
