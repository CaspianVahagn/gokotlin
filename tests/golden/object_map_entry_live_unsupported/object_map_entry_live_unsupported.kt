// P-845: the types outside of the lambda name one class, but each copy of the object reads the map of its own step
inline fun <T> twice(m: Map<Int, String>, f: (Map.Entry<Int, String>) -> T): List<T> { val out = mutableListOf<T>(); for (e in m) { out += f(e); out += f(e) }; return out }
fun main() {
    val m = mutableMapOf(1 to "x")
    println(twice(m) { e -> val o = object { fun r() = e.value }; m[1] = "w"; o }.map { it.r() })
}
