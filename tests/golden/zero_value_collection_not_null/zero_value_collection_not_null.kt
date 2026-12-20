// P-424 (Q1076, ADR-0019, ADR-0050): the zero value of a non-null read-only collection is the empty collection, never a nil one
inline fun <reified T> z(): T = zeroValue<T>()

class Holder {
    val items: List<Int> = z<List<Int>>()
}

fun fromFunction(): Map<String, Int> = z<Map<String, Int>>()

fun main() {
    val xs: List<Int>? = z<List<Int>>()
    val s: Set<String>? = z<Set<String>>()
    val m: Map<String, Int>? = z<Map<String, Int>>()
    val c: Collection<Long>? = z<Collection<Long>>()
    println("${xs == null} ${s == null} ${m == null} ${c == null}")
    println("${xs?.size} ${s?.size} ${m?.size} ${c?.size}")
    println(fromFunction() == null)
    println(fromFunction().isEmpty())
    println(Holder().items.size)
    val n: List<Int>? = z<List<Int>?>()
    println(n == null)
}
