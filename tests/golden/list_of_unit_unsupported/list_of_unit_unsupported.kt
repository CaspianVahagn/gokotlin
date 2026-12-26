// P-648: what has no Go type beside a list of `Unit`: `Unit?`, `Nothing` as an element, a comparison with `Unit`.
fun check2(a: Int) { if (a > 2) error("big") }
fun main() {
    println(runCatching { check2(1) }.getOrNull())
    val u: Unit? = null
    println(listOf(Unit, null))
    println(listOf(1).map { error("x") })
    println(listOf(1).zipWithNext { a, b -> if (a > b) Unit else null })
    val m = listOf(1).map { println(it) }
    println(m[0] == Unit)
    println(arrayOf(Unit).size)
    println(m[0].toString())
    println(mapOf("a" to Unit))
    println(listOf("a").associateWith { println(it) })
    println(setOf(Unit))
    println(sequenceOf(1, 2).map { println(it) }.toList())
    println(sequenceOf(1, 2).onEach { println(it) }.toList())
}
