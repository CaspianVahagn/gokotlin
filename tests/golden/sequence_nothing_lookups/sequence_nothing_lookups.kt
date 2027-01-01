inline fun <T> Sequence<T>.has(x: T): Boolean { for (c in this) if (c == x) return true; return false }
fun main() {
    val q = sequenceOf(1, 2).mapNotNull { println("walk $it"); null }
    println("a " + q.contains(1))
    println("b " + (1 in q) + q.indexOf("x") + q.lastIndexOf(2))
    println("c " + q.has(1))
    println("d " + (q + "a").toList() + (q + sequenceOf(1)).toList())
    println("e " + q.toList() + q.count() + q.firstOrNull())
    println("f " + (q - "a").toList())
}
