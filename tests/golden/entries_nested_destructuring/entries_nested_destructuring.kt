// P-833: the entries of a loop in an argument of a function of `m.entries` (`fold(other.mapValues { (a, b) -> .. }) { .. }`) are those of the other map
fun main() {
    println(mapOf(1 to 2).entries.fold(mapOf(3 to 4).mapValues { (a, b) -> a + b }) { acc, (k, v) -> acc.mapValues { (c, d) -> d + v } })
    println(mapOf(1 to 2).entries.fold(mapOf(3 to 4).mapKeys { (a, b) -> a + b }) { acc, (k, v) -> acc.mapKeys { (c, d) -> c + d + k + v } })
    println(mapOf(1 to 2).entries.fold(mapOf(3 to 4).filter { (a, b) -> a < b }) { acc, (k, v) -> val m = acc.toMutableMap(); m[3] = m.getValue(3) + k + v; m })
    println(mapOf("a" to 1).entries.fold(mapOf("b" to 2).entries.associate { (k, v) -> k + v to v }) { acc, (k, v) -> acc.mapValues { (kk, vv) -> kk.length + vv + v + k.length } })
    // these read the values of `walked` for the keys of `other`
    val walked = mutableMapOf(1 to 2)
    val other = mapOf(1 to 100, 5 to 7)
    println(walked.entries.fold(other.entries.sumOf { (k, v) -> k * v }) { acc, (k, v) -> walked[k] = 7; acc + v })
    println(walked.entries.fold(other.entries.maxOf { it.value }) { acc, e -> walked[e.key] = 8; acc + e.value })
    // the entries of the walk itself still show what the lambda writes
    val m = mutableMapOf(1 to 1)
    println(m.entries.fold(m.map { (k, v) -> k + v }.sum()) { acc, e -> m[1] = 50; acc + e.value })
    println(m.entries.joinToString(mapOf(3 to 4).entries.joinToString { (a, b) -> "$a$b" }, prefix = "<") { e -> m[1] = 77; "${e.key}-${e.value}" })
    println(m[1])
}
