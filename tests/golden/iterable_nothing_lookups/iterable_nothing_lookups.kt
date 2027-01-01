class K(val n: Int) {
    override fun equals(other: Any?): Boolean { println("equals"); return other == null || other is K && other.n == n }
    override fun hashCode(): Int { println("hash"); return n }
}
class Empty : Iterable<Nothing> {
    override fun iterator(): Iterator<Nothing> { println("iterator"); return emptyList<Nothing>().iterator() }
}
fun e(): List<Nothing> { println("e"); return listOf(1).mapNotNull { null } }
fun one(): Int { println("one"); return 1 }
inline fun <T> has(xs: List<T>, x: T) = xs.contains(x)
fun main() {
    println("a " + listOf(1).mapNotNull { null }.contains(1))
    val e = listOf(1).mapNotNull { null }
    println("b " + e.contains(1) + e.contains("x") + e.contains(null) + e.contains(1.5))
    println("c " + e.indexOf(1) + e.indexOf("x") + e.indexOf(null))
    println("d " + e.lastIndexOf(1) + e.lastIndexOf("x"))
    println("e " + (1 in e) + (1 !in e) + ("s" in e))
    println("f " + e.containsAll(listOf(1)) + e.containsAll(listOf<Int>()) + e.containsAll(setOf("a")))
    println("g " + e().contains(one()))
    println("h " + (one() in e()))
    println("i " + e().indexOf(one()))
    val s = e.toSet()
    println("j " + s.contains(1) + (1 in s) + s.contains("x") + s.containsAll(listOf(1)))
    val c: Collection<Nothing> = e
    println("k " + c.contains(1) + (null in c))
    val i: Iterable<Nothing> = e
    println("l " + i.contains(1) + i.indexOf(1) + i.lastIndexOf("x") + ("x" in i))
    println("m " + Empty().contains(1) + Empty().indexOf("x"))
    println("n " + e.contains(K(1)) + e.indexOf(K(2)) + i.contains(K(3)))
    val n: Int? = if (e.isEmpty()) 3 else null
    println("o " + e.contains(n) + (n in e))
    if (e.contains(1)) println("p") else println("not p")
    e.contains(one())
    println("q " + has(e, 1))
    val m = e.toMutableList()
    println("r " + m.contains(1) + m.indexOf("x") + m.remove("x") + m.size)
    m.remove("y")
    val q = e.asSequence()
    println("s " + q.contains(1) + (1 in q) + q.indexOf(1))
    println("t " + (e - 1) + (e + 1) + (e - listOf(1)) + e.toList())
    println("u " + when (1) { in e -> "in"; else -> "out" })
    val nn = listOf(null, null)
    println("v " + nn.contains(null) + nn.indexOf(null) + nn.lastIndexOf(null) + (null in nn))
    val sh: List<Any> = e
    println("w " + sh.contains(1) + sh.indexOf("x"))
    val no: List<Nothing>? = if (n == 3) null else e
    println("x " + no?.contains(1) + (no?.indexOf("x") ?: "none"))
    println("y " + e.distinct().contains(1) + e.reversed().contains(2) + e.filter { true }.contains(3))
}
