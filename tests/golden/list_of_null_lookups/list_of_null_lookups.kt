class K(val n: Int) {
    override fun equals(other: Any?): Boolean { println("equals"); return other == null || other is K && other.n == n }
    override fun hashCode(): Int { println("hash"); return n }
}
fun main() {
    val nn = listOf(null, null)
    val s: String? = nn.firstOrNull()
    val t: String? = if (nn.size == 2) "t" else null
    println("b " + nn.contains(s) + nn.indexOf(s) + (s in nn) + nn.lastIndexOf(s))
    println("c " + nn.contains(t) + nn.indexOf(t) + (t in nn) + nn.lastIndexOf(t))
    val k: K? = if (nn.size == 2) K(1) else null
    println("d " + nn.contains(k) + nn.indexOf(k))
    val i: Iterable<Nothing?> = nn
    println("e " + i.contains(t) + i.indexOf(s) + i.contains(k))
    val m = nn.toMutableList()
    println("f " + m.remove(t) + m.remove(s) + m.size)
}
