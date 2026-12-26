// P-630: a removed entry keeps its last value, as in Kotlin: where the body removes a key, the read of the value falls back to the step's (`rt.GetOrDefault`); a constructor, a
// delegated property and a call of the program count as possible writes and removals.
class Init(m: MutableMap<String, Int>) { init { m["a"] = 700 } }
class Lazy2(val m: MutableMap<String, Int>) { val x: Int by lazy { m["a"] = 800; 1 } }
fun main() {
    val src = mutableMapOf("a" to 7); val dst = mutableMapOf<String, Int>()
    for (e in src) { dst[e.key] = e.value; src.remove(e.key); println("moved ${e.key} ${e.value}"); break }
    println("$src $dst")
    src["a"] = 8; src.forEach { e -> dst[e.key] = e.value; src.remove(e.key); println("moved2 ${e.value}") }
    src["a"] = 9; println(src.map { e -> dst["z"] = 1; src.remove("a"); e.value }); println(src)
    src["a"] = 10; println(src.filter { e -> dst["y"] = 1; src.remove("a"); e.value == 10 })
    src["a"] = 11; for (e in src) { src["a"] = 12; src.remove("a"); println(e.value) }
    val s2 = linkedMapOf("a" to 1); val d2 = linkedMapOf<String, Int>(); for (e in s2.entries) { d2[e.key] = e.value; s2.remove(e.key); println("m3 ${e.value} $e"); break }
    val m = mutableMapOf("a" to 1); println(m.map { e -> Init(m); e.value }); for (e in m) { m["a"] = 1; Init(m); println(e.value) }; for (e in m) { m["a"] = 2; println(e.value) }
    val m4 = mutableMapOf("a" to 1); for (e in m4) { Init(m4); println(e.value) }
    val l = Lazy2(m); println(m.map { e -> l.x; e.value })
    src["a"] = 5; src.forEach { e -> dst[e.key] = 6; src.clear(); println(e.value) }
}
