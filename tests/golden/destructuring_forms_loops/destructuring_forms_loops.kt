// P-514: the destructuring forms of Kotlin 2.5, `(val b, val a)` by name and `[a, b]` by position, in loops: over a map and `withIndex()` they are the two variables of the Go `range`
fun main() {
    val m = mapOf(1 to "one")
    for ([k, v] in m) println("$k $v")
    for ((val key, val value) in m) println("$key $value")
    for ((val value, val key) in m) println("$value $key")
    for ((val v = value) in m) println(v)
    for ((val k = key, val k2 = key) in m) println(k + k2)
    for ((val value, val key) in m) { val f = { value + key }; println(f()) }
    for ((val value, val key) in m.entries) println("$value $key")
    val mm = mutableMapOf("a" to 1)
    for ((val value, val key) in mm) { mm[key] = 5; println("$value $key ${mm[key]}") }
    m.forEach { (val value, val key) -> println("$value $key") }
    println(m.map { (val value, val key) -> "$value$key" })
    println(m.filter { (val value) -> value == "one" })
    val xs = listOf("a", "b")
    for ([i, x] in xs.withIndex()) println("$i $x")
    for ((val value, val index) in xs.withIndex()) println("$value $index")
    for ((val w = value) in xs.withIndex()) println(w)
    for ((val i = index, val j = index) in xs.withIndex()) println(i + j)
    for ((val value, val index) in arrayOf("c").withIndex()) println("$value $index")
    for ((val value, val index) in xs.asSequence().withIndex()) println("$value $index")
    for ((val value, val index) in "xy".withIndex()) println("$value $index")
    for ((val value, val index) in setOf(7).withIndex()) println("$value $index")
    println(xs.withIndex().map { (val value, val index) -> "$value$index" })
    for ((val second, val first) in listOf(1 to 2).asSequence()) println(second - first)
    for ((val second, val first) in setOf(1 to 2)) println(second - first)
    for ((val third, val first) in arrayOf(Triple(1, 2, 3))) println(third - first)
}
