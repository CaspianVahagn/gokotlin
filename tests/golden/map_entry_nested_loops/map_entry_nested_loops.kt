// P-764: a function of a map in the lambda of another one: each entry belongs to its own map, also where the types are a class or a type parameter
class Dog(val name: String) { override fun toString() = name }

fun names(m: Map<Int, Map<Int, Dog>>): Map<Int, Map<Int, String>> = m.mapValues { (_, v) -> v.mapValues { it.value.name } }
fun texts(m: Map<Int, Map<Int, Dog>>): Map<Int, Map<Int, String>> = m.mapValues { (_, v) -> v.mapValues { "${it.value}".take(3) } }
fun <A, B> plusOne(m: Map<A, Map<B, Int>>): Map<A, Map<B, Int>> = m.mapValues { e -> e.value.mapValues { it.value + 1 } }
fun <A, B> copied(m: MutableMap<A, MutableMap<B, MutableList<Int>>>): Map<A, Map<B, List<Int>>> = m.mapValues { (_, v) -> v.mapValues { it.value.toList() } }

fun main() {
    val dogs = mapOf(1 to mapOf(2 to Dog("rex")), 4 to mapOf(2 to Dog("bo"), 3 to Dog("ada")))
    println(names(dogs))
    println(texts(dogs))
    println(dogs.mapValues { (k, v) -> v.filter { (kk, d) -> kk == 2 && d.name != "" }.size + k })
    println(plusOne(mapOf(1 to mapOf(2 to 3))))
    println(copied(mutableMapOf(1 to mutableMapOf("a" to mutableListOf(2)))))

    // a write of the outer map in its lambda: its entry is live, the one of the other map in the lambda stays its own
    val m = mutableMapOf(1 to 10)
    val n = mapOf(5 to 6)
    println(m.map { e -> m[e.key] = 11; n.mapValues { f -> e.value + f.value } })
    println(m.mapValues { e -> m[e.key] = 12; m.remove(e.key); n.mapValues { f -> e.value + f.value } })
    m[1] = 10
    m.entries.forEach { e -> m[e.key] = 13; n.entries.forEach { f -> println("$e $f ${e.value + f.value}") } }
    m.entries.forEach { (k, v) -> m[k] = 14; n.entries.forEach { (a, b) -> println(k + v + a + b) } }
    println(m.entries.map { e -> m[e.key] = 15; n.map { f -> f.value + e.value } })
    println(m.entries.map { e -> m[e.key] = 16; m.map { f -> m[f.key] = f.value + 1; f.value + e.value } })
}
