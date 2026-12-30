// P-849: what stays refused: a map with a key or value of the type `Nothing`, and a set in a variable of another set type
fun main() {
    val xs = listOf(1, 2).mapNotNull { null }
    println(xs.associateBy { 1 })
    println(xs.associateWith { 1 })
    val s: Set<String> = xs.toSet()
    println(s)
}
