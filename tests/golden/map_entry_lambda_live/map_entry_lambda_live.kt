// P-630: the entry that a lambda of a map function receives is live, as in Kotlin: after a write of the map in the lambda, `e.value` (and the value that `filter` puts into its
// result) reads the map again. `unchanged` writes nothing: the loop's own variable.

fun bump(m: MutableMap<String, Int>) { m["a"] = m.getValue("a") + 1000 }
fun fH0() {
    val m = mutableMapOf("a" to 1)
    m.forEach { e -> m[e.key] = e.value + 1; println(e.value) }
    println(m)
}
fun fH1() {
    val m = mutableMapOf("a" to 1)
    println(m.filter { e -> m["a"] = 50; e.value == 50 })
    println(m)
}
fun fH2() {
    val m = mutableMapOf("a" to 1)
    println(m.filterNot { e -> m["a"] = 51; e.value != 51 })
    println(m)
}
fun fH3() {
    val m = mutableMapOf("a" to 1)
    println(m.filterValues { x -> m["a"] = 52; x > 0 })
    println(m)
}
fun fH4() {
    val m = mutableMapOf("a" to 1)
    println(m.filterKeys { x -> m["a"] = 53; x == "a" })
    println(m)
}
fun fH5() {
    val m = mutableMapOf("a" to 1)
    println(m.map { e -> m["a"] = 60; e.value })
    println(m)
}
fun fH6() {
    val m = mutableMapOf("a" to 1)
    println(m.mapNotNull { e -> m["a"] = 61; e.value })
    println(m)
}
fun fH7() {
    val m = mutableMapOf("a" to 1)
    println(m.flatMap { e -> m["a"] = 62; listOf(e.value) })
    println(m)
}
fun fH8() {
    val m = mutableMapOf("a" to 1)
    println(m.any { e -> m["a"] = 70; e.value == 70 })
    println(m)
}
fun fH9() {
    val m = mutableMapOf("a" to 1)
    println(m.all { e -> m["a"] = 71; e.value == 71 })
    println(m)
}
fun fH10() {
    val m = mutableMapOf("a" to 1)
    println(m.none { e -> m["a"] = 72; e.value == 72 })
    println(m)
}
fun fH11() {
    val m = mutableMapOf("a" to 1)
    println(m.count { e -> m["a"] = 73; e.value == 73 })
    println(m)
}
fun fH12() {
    val m = mutableMapOf("a" to 1)
    println(m.mapValues { e -> m["a"] = 90; e.value })
    println(m)
}
fun fH13() {
    val m = mutableMapOf("a" to 1)
    println(m.mapKeys { e -> m["a"] = 91; e.key + e.value })
    println(m)
}
fun fH14() {
    val m = mutableMapOf("a" to 1)
    println(m.mapKeys { e -> m["a"] = 92; e.key })
    println(m)
}
fun fH15() {
    val m = mutableMapOf("a" to 1)
    m.onEach { e -> m["a"] = 93; println(e.value) }
    println(m)
}
fun fH16() {
    val m = mutableMapOf("a" to 1)
    println(m.firstNotNullOfOrNull { e -> m["a"] = 94; e.value })
    println(m)
}
fun fH17() {
    val m = mutableMapOf("a" to 1)
    println(m.maxOf { e -> m["a"] = 95; e.value })
    println(m)
}
fun fH18() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.map { e -> m["a"] = 80; e.value })
    println(m)
}
fun fH19() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.filter { e -> m["a"] = 81; e.value == 81 }.size)
    println(m)
}
fun fH20() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.associate { e -> m["a"] = 82; e.key to e.value })
    println(m)
}
fun fH21() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.groupBy { e -> m["a"] = 83; e.value }.keys)
    println(m)
}
fun fH22() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.sortedBy { e -> m["a"] = 84; e.value }.map { it.value })
    println(m)
}
fun fH23() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.partition { e -> m["a"] = 85; e.value == 85 }.first.size)
    println(m)
}
fun fH24() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.sumOf { e -> m["a"] = 86; e.value })
    println(m)
}
fun fH25() {
    val m = mutableMapOf("a" to 1)
    println(m.map { e -> m["a"] = 87; e.toPair() })
    println(m)
}
fun fH26() {
    val m = mutableMapOf("a" to 1)
    println(m.map { e -> m["a"] = 88; e })
    println(m)
}
fun fH27() {
    val m = mutableMapOf("a" to 1)
    println(m.map { e -> m["a"] = 89; "$e" })
    println(m)
}
fun fH28() {
    val m = mutableMapOf("a" to 1)
    m.forEach { e -> bump(m); println(e.value) }
    println(m)
}
fun fH29() {
    val m = mutableMapOf("a" to 1)
    m.forEach { (k, v) -> m[k] = v + 1; println(v) }
    println(m)
}
fun fH30() {
    val m = mutableMapOf("a" to 1)
    m.forEach { e -> val (k, v) = e; m[k] = v + 1; println("$v ${e.value}") }
    println(m)
}
fun fH31() {
    val m = mutableMapOf("a" to 1)
    m.forEach { e -> println(e.value); m[e.key] = 100; run { println(e.value) } }
    println(m)
}
fun bump(m: LinkedHashMap<String, Int>) { m["a"] = m.getValue("a") + 1000 }
fun fL0() {
    val m = linkedMapOf("a" to 1)
    m.forEach { e -> m[e.key] = e.value + 1; println(e.value) }
    println(m)
}
fun fL1() {
    val m = linkedMapOf("a" to 1)
    println(m.filter { e -> m["a"] = 50; e.value == 50 })
    println(m)
}
fun fL2() {
    val m = linkedMapOf("a" to 1)
    println(m.filterValues { x -> m["a"] = 52; x > 0 })
    println(m)
}
fun fL3() {
    val m = linkedMapOf("a" to 1)
    println(m.mapValues { e -> m["a"] = 90; e.value })
    println(m)
}
fun fL4() {
    val m = linkedMapOf("a" to 1)
    println(m.mapKeys { e -> m["a"] = 91; e.key + e.value })
    println(m)
}
data class K(val a: Int)
fun hashed() {
    val m = mutableMapOf(K(1) to 1)
    m.forEach { e -> m[e.key] = e.value + 1; println(e.value) }
    println(m.filter { e -> m[K(1)] = 50; e.value == 50 }.values)
    println(m.map { e -> m[K(1)] = 60; e.value })
}
fun unchanged(m: Map<String, Int>): List<Int> = m.filter { (_, v) -> v > 0 }.map { e -> twice(e.value) }

fun twice(n: Int) = n * 2

fun main() {
    println("fH0()"); fH0()
    println("fH1()"); fH1()
    println("fH2()"); fH2()
    println("fH3()"); fH3()
    println("fH4()"); fH4()
    println("fH5()"); fH5()
    println("fH6()"); fH6()
    println("fH7()"); fH7()
    println("fH8()"); fH8()
    println("fH9()"); fH9()
    println("fH10()"); fH10()
    println("fH11()"); fH11()
    println("fH12()"); fH12()
    println("fH13()"); fH13()
    println("fH14()"); fH14()
    println("fH15()"); fH15()
    println("fH16()"); fH16()
    println("fH17()"); fH17()
    println("fH18()"); fH18()
    println("fH19()"); fH19()
    println("fH20()"); fH20()
    println("fH21()"); fH21()
    println("fH22()"); fH22()
    println("fH23()"); fH23()
    println("fH24()"); fH24()
    println("fH25()"); fH25()
    println("fH26()"); fH26()
    println("fH27()"); fH27()
    println("fH28()"); fH28()
    println("fH29()"); fH29()
    println("fH30()"); fH30()
    println("fH31()"); fH31()
    println("fL0()"); fL0()
    println("fL1()"); fL1()
    println("fL2()"); fL2()
    println("fL3()"); fL3()
    println("fL4()"); fL4()
    hashed()
    println(unchanged(mapOf("a" to 1)))
}
