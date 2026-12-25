// P-498, P-499: what does not exist names the way out
fun main() {
    val list = mutableListOf(1, 2, 3)
    list.removeIf { it > 1 }
    list.replaceAll { it + 1 }
    list.subList(0, 1).clear()
    list.asReversed()
    val set = mutableSetOf(1)
    set.iterator().remove()
    val map = mutableMapOf(1 to 2)
    map.keys.removeAll { it > 0 }
    map.values.removeAll { it > 0 }
    map.entries.removeAll { it.value > 0 }
    for (e in map.entries) e.setValue(3)
    map.merge(1, 2) { a, b -> a + b }
    map.compute(1) { _, v -> v }
    map.computeIfAbsent(1) { 2 }
    map.computeIfPresent(1) { _, v -> v }
    map.replaceAll { _, v -> v }
    println(sequenceOf(1).asIterable())
    val deque = ArrayDeque<Int>()
    val asList: List<Int> = deque
}
