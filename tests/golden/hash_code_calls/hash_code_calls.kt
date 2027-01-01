// P-869: how often a hashCode of the program runs, compared with the JVM: not at all for the only element of `setOf(x)` and `mapOf(x to 1)`, once for `add`, `remove` and each element
// of `distinct()`.
var hashes = 0

class K(val n: Int) {
    override fun hashCode(): Int {
        hashes++
        return n % 7
    }

    override fun equals(other: Any?) = other is K && other.n == n

    override fun toString() = "K$n"
}

fun count(name: String, f: () -> Any?) {
    hashes = 0
    val result = f()
    val n = hashes
    println("$name: $n -> $result")
}

fun main() {
    val a = K(1)
    val b = K(2)
    val same = K(1)
    val near = K(8) // the hash of a, another key

    count("setOf none") { setOf<K>().size }
    count("setOf one") { setOf(a) }
    count("setOf two") { setOf(a, b).size }
    count("one: in") { same in setOf(a) }
    count("one: not in") { near in setOf(a) }
    count("one: ==") { setOf(a) == setOf(same) }
    count("one: + other") { (setOf(a) + b).size }
    count("one: + same") { (setOf(a) + same).size }
    count("one: - same") { (setOf(a) - same).size }
    count("one: loop") { var n = 0; for (k in setOf(a)) n += k.n; n }
    count("one: hashCode") { setOf(a).hashCode() }
    count("mutableSetOf one") { mutableSetOf(a).size }
    count("mapOf one") { mapOf(a to 1) }
    count("mapOf two") { mapOf(a to 1, b to 2).size }
    count("map of one: get") { mapOf(a to 1)[same] }
    count("map of one: no") { mapOf(a to 1)[near] }
    count("map of one: containsKey") { mapOf(a to 1).containsKey(same) }
    count("map of one: getValue") { mapOf(a to 1).getValue(same) }
    count("map of one: +") { (mapOf(a to 1) + (b to 2)).size }
    count("map of one: ==") { mapOf(a to 1) == mapOf(same to 1) }
    count("map of one: keys") { same in mapOf(a to 1).keys }
    count("list in a set") { setOf(listOf(a, b)).size }
    count("pair as the key") { mapOf((a to b) to 1).size }
    count("lists in a set") { listOf(same) in setOf(listOf(a, b), listOf(a)) }

    val many = List(90) { K(it) }
    val set = many.toMutableSet()
    count("remove from a set") { for (k in many.take(80)) set.remove(k); set.size }
    count("add again") { for (k in many.take(5)) set.add(k); set.map { it.n }.sorted() }
    count("remove a missing one") { set.remove(K(200)) }
    count("remove as a condition") { if (set.remove(K(89))) "gone" else "no" }
    count("add as a condition") { if (!set.add(K(88))) "there" else "new" }
    val map = many.associateWith { it.n }.toMutableMap()
    count("remove from a map") { for (k in many) map.remove(k); map.size }
    count("empty after that") { map[a] }

    count("distinct") { listOf(a, b, same, near).distinct() }
    count("distinct of an array") { arrayOf(a, b, same).distinct() }
    count("distinct of a sequence") { sequenceOf(a, b, same).distinct().toList() }
    count("distinct of a set") { setOf(a, b).distinct() }
    count("distinctBy") { listOf(1, 2, 1, 8).distinctBy { K(it) } }
    count("distinctBy of a sequence") { sequenceOf(1, 2, 1, 8).distinctBy { K(it) }.toList() }
}
