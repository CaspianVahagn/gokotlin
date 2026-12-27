// P-764: the copies that the refusals of a map as a wider map name
fun pass(m: MutableMap<Int, MutableList<String>>): Map<Int, List<String>> = m.mapValues { it.value.toList() }
class R<K, V>(val m: MutableMap<K, MutableList<V>>) { fun all(): Map<K, List<V>> = m.mapValues { it.value.toList() }; val now: Map<K, List<V>> get() = m.mapValues { it.value.toList() } }
fun <K, V> MutableMap<K, MutableList<V>>.ro(): Map<K, List<V>> = this.mapValues { it.value.toList() }
fun nul(m: MutableMap<Int, MutableList<String>>?): Map<Int, List<String>>? = m?.mapValues { it.value.toList() }
fun <A, B> nest(m: MutableMap<A, MutableMap<B, MutableList<Int>>>): Map<A, Map<B, List<Int>>> = m.mapValues { (_, v) -> v.mapValues { it.value.toList() } }
fun vals(m: MutableMap<Int, MutableList<String>?>): Map<Int, List<String>?> = m.mapValues { it.value?.toList() }
fun ints(m: MutableMap<String, Int>): Map<String, Int?> = m.mapValues<String, Int, Int?> { it.value }
fun <K> gints(m: MutableMap<K, Int>): Map<K, Int?> = m.mapValues<K, Int, Int?> { it.value }
fun anys(m: MutableMap<String, Int>): Map<String, Any> = m.mapValues<String, Int, Any> { it.value }
fun lany(m: MutableMap<String, MutableList<Int>>): Map<String, Any> = m.mapValues<String, MutableList<Int>, Any> { it.value }
fun deep(m: MutableMap<Int, MutableList<MutableList<Int>>>): Map<Int, List<List<Int>>> = m.mapValues { it.value.map { it.toList() } }
fun main() {
    val m = mutableMapOf(1 to mutableListOf("a"))
    println(pass(m)); println(R(m).all()); println(R(m).now); println(m.ro()); println(nul(m)); println(nul(null))
    println(nest(mutableMapOf(1 to mutableMapOf("b" to mutableListOf(2)))))
    println(vals(mutableMapOf(1 to null))); println(vals(mutableMapOf(1 to mutableListOf("x"))))
    println(ints(mutableMapOf("a" to 1))); println(gints(mutableMapOf(2 to 1))); println(anys(mutableMapOf("a" to 1))); println(lany(mutableMapOf("a" to mutableListOf(1))))
    println(deep(mutableMapOf(1 to mutableListOf(mutableListOf(3)))))
    val r = pass(m); m[1]!!.add("b"); m[2] = mutableListOf(); println(r)
}
