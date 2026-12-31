// P-873: Kotlin takes `listOf(1)` for a collection of keys here, whose type is then `Any`: the map would keep its entry
fun main() {
    println(mapOf(listOf(1) to 2) - listOf(1))
}
