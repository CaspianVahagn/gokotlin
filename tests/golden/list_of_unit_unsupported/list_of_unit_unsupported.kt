// P-648, P-662: what has no Go type beside a list of `Unit`: `Unit?`, `Nothing` as an element, `Unit` as the value of a map or an element of a set.
fun check2(a: Int) { if (a > 2) error("big") }
fun main() {
    println(runCatching { check2(1) }.getOrNull())
    val u: Unit? = null
    println(listOf(Unit, null))
    println(listOf(1).map { error("x") })
    println(listOf(1).zipWithNext { a, b -> if (a > b) Unit else null })
    println(mapOf("a" to Unit))
    println(listOf("a").associateWith { println(it) })
    println(setOf(Unit))
}
