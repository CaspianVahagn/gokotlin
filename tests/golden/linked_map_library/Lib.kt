package lib

// P-506: linked maps and sets in the API of a library; the program is compiled against its header too
class Registry(val name: String) {
    val entries: LinkedHashMap<String, Int> = linkedMapOf()
    var tags: LinkedHashSet<String>? = null

    fun add(key: String, value: Int): Registry {
        entries[key] = value
        return this
    }
}

data class Point(val x: Int, val y: Int)

object Defaults {
    val points = linkedMapOf(Point(1, 2) to "b", Point(0, 0) to "a")
}

fun <K, V> lastKey(m: LinkedHashMap<K, V>): K? = m.keys.lastOrNull()

fun <T> distinctOf(xs: List<T>): LinkedHashSet<T> = LinkedHashSet(xs)

inline fun <K, V> LinkedHashMap<K, V>.eachEntry(action: (K, V) -> Unit) {
    for ((k, v) in this) action(k, v)
}

fun merged(vararg maps: LinkedHashMap<String, Int>): LinkedHashMap<String, Int> {
    val all = LinkedHashMap<String, Int>()
    for (m in maps) all.putAll(m)
    return all
}

interface Store {
    fun load(): LinkedHashMap<Int, LinkedHashSet<String>>
}
