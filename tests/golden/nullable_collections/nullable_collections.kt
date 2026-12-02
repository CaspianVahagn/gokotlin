// Q199, ADR-0019: nullable collections. `null` is a nil slice / map; every collection the program makes is non-nil.
class Order(val id: Int, val tags: List<String>?, var notes: MutableList<String>? = null)

fun firstOrNull(xs: List<Int>?): Int? {
    if (xs == null || xs.isEmpty()) return null
    return xs[0]
}

fun sizeOf(xs: List<Int>?): Int = xs?.size ?: 0

fun orEmpty(xs: List<Int>?): List<Int> = xs ?: emptyList()

fun find(id: Int): List<Int>? = if (id > 0) listOf(id, id * 2) else null

fun counts(m: Map<String, Int>?): Int {
    if (m != null) return m.size
    return -1
}

fun labels(s: Set<String>?): String = if (s == null) "none" else "set of ${s.size}"

fun addOne(xs: MutableList<Int>?) {
    xs?.add(1)
}

fun main() {
    var a: List<Int>? = null
    println(a)
    println(a == null)
    println(sizeOf(a))
    println(orEmpty(a))
    a = listOf(1, 2, 3)
    println(a)
    println(a?.size)
    println(sizeOf(a))
    println(firstOrNull(a))
    println(firstOrNull(null))
    println(firstOrNull(emptyList()) == null)
    if (a != null) {
        println(a.size + a[0])
        for (x in a) println(x)
    }
    println(a!!.size)
    println(2 in a)

    println(find(3))
    println(find(0))
    println(find(0) ?: listOf(-1))
    println(find(0)?.size)
    println(find(1)?.size)

    // an empty collection is not null
    val empty: List<Int>? = emptyList()
    println(empty == null)
    println(empty)
    val filtered: List<Int>? = listOf(1, 2).filter { it > 5 }
    println(filtered == null)
    val sorted: List<Int>? = listOf<Int>().sorted()
    println(sorted == null)
    println(a == listOf(1, 2, 3))
    println(a != null && a == find(1))

    val m: Map<String, Int>? = mapOf("a" to 1)
    println(counts(m))
    println(counts(null))
    println(counts(emptyMap()))
    println(m)
    val noMap: Map<String, Int>? = null
    println("map: $noMap")
    println(noMap?.size)

    println(labels(setOf("x", "y")))
    println(labels(null))
    val noSet: Set<Int>? = null
    println(noSet)

    val ml: MutableList<Int>? = mutableListOf(5)
    addOne(ml)
    println(ml)
    val noMl: MutableList<Int>? = null
    addOne(noMl)
    println(noMl)
    val asList: List<Int>? = ml
    println(asList)
    val orMl: List<Int> = noMl ?: listOf(0)
    println(orMl)

    val o = Order(1, listOf("x"))
    println(o.tags)
    println(o.notes)
    o.notes = mutableListOf("n")
    o.notes?.add("m")
    println(o.notes)
    println(Order(2, null).tags?.size)

    val byKey = mapOf("k" to listOf(1, 2))
    println(byKey["k"])
    println(byKey["z"])
    println(byKey["z"]?.size ?: 0)
    val lists: List<List<Int>?> = listOf(listOf(1), null)
    println(lists)
    println(lists.size)
    val s: String = a.toString()
    println(s)
}
