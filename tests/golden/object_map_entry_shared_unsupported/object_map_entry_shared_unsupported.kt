// P-845: as object_map_entry_live_unsupported, where it is the inline function that writes the map
inline fun <T> twice(m: MutableMap<Int, String>, f: (Map.Entry<Int, String>) -> T): List<T> { val out = mutableListOf<T>(); for (e in m) { out += f(e); out += f(e); m[1] = "w" }; return out }
fun main() {
    println(twice(mutableMapOf(1 to "x")) { e -> object { fun r() = e.value } }.map { it.r() })
}
