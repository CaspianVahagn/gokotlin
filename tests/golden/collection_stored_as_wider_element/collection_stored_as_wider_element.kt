// P-481 (Q1223): a list stored as an element, a value or a hashed key of a wider type (`xs.add(ints)` of a `MutableList<List<Int?>>`, `m[ints]` of a `Map<List<Int?>, V>`).
fun keys() {
    val m: MutableMap<List<Int?>, Int> = mutableMapOf(listOf(1) to 1); val k = listOf(1); println(m[k]); println(m[listOf(1)]); m[k] = 2; m[listOf(3)] = 4; println(m); println(m.containsKey(k)); val s: MutableSet<List<Any>> = mutableSetOf(listOf(1)); println(k in s); s.add(k); println(s.size); println(m.getOrDefault(k, 0)); m.remove(k); println(m)
}

fun main() {
    keys()
    val l = listOf(1); val xs: MutableList<List<Int?>> = mutableListOf(l); xs.add(l); xs.add(listOf(2)); xs[0] = l; println(xs); val m: MutableMap<String, List<Any>> = mutableMapOf("a" to l); m["b"] = l; m.put("c", l); println(m["b"]); println(m.getOrDefault("z", l)); println(xs.contains(l)); println(m.containsValue(l))
}
