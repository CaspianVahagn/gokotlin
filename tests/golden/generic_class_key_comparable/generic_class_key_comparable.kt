// P-140: a type parameter of a generic class used as a map key or set element in its members is comparable; indexOf/contains need no comparable (P-176).
class Registry<K> {
    private val seen = mutableSetOf<K>()
    private val counts = mutableMapOf<K, Int>()
    private val order = mutableListOf<K>()

    fun add(k: K) {
        seen.add(k)
        counts[k] = (counts[k] ?: 0) + 1
        order.add(k)
    }

    fun count(k: K): Int = counts[k] ?: 0
    fun has(k: K): Boolean = k in seen
    fun position(k: K): Int = order.indexOf(k)
}

class Bag<T>(private val items: List<T>) {
    fun has(x: T): Boolean = items.contains(x)
}

fun main() {
    val r = Registry<String>()
    r.add("a")
    r.add("b")
    r.add("a")
    println(r.count("a"))
    println(r.has("b"))
    println(r.has("z"))
    println(r.position("b"))
    println(Bag(listOf(1, 2, 3)).has(2))
}
