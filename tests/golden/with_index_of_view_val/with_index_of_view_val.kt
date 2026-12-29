// P-821: `withIndex()` of a `val` that holds a map view, a set, a `Collection` or an array, as a value that is passed on and walked twice.

data class Id(val n: Int)

class Bag(val xs: List<Int>) : Iterable<Int> {
    override fun iterator() = xs.iterator()
}

class Holder<T>(val c: Collection<T>) {
    val indexed = c.withIndex()
}

fun <T> texts(ws: Iterable<IndexedValue<T>>): List<String> = ws.map { "${it.index}:${it.value}" }

fun total(ws: Iterable<IndexedValue<Int>>): Int {
    var n = 0
    for ((i, x) in ws) n += i + x
    return n
}

fun valuesOf(m: Map<Int, Int>): Iterable<IndexedValue<Int>> {
    val vs = m.values
    return vs.withIndex()
}

fun <T> ofSet(s: Set<T>): Iterable<IndexedValue<T>> = s.withIndex()

fun <T, C : Collection<T>> ofBounded(c: C): Iterable<IndexedValue<T>> = c.withIndex()

/** Sets whose elements Go keeps as key structs, or in the hashed set of `rt`. */
fun otherKeys() {
    val ids = setOf(Id(1))
    val wi = ids.withIndex()
    println("data class ${texts(wi)} ${wi.first().value.n}")
    val byId = mapOf(Id(2) to Id(3))
    val keys = byId.keys
    println("keys ${texts(keys.withIndex())}")
    val lists = setOf(listOf(1, 2))
    val wl = lists.withIndex()
    println("lists ${texts(wl)}")
    val byList = mapOf(listOf(4) to "v")
    val listKeys = byList.keys
    println("list keys ${texts(listKeys.withIndex())}")
}

fun main() {
    val m = mapOf(1 to 2)

    val vs = m.values
    val ws = vs.withIndex()
    println(ws.fold(0) { a, (_, x) -> a + x })
    println("values ${total(ws)} ${total(ws)} ${texts(ws)}")

    val ks = m.keys
    val wk = ks.withIndex()
    println("keys ${wk.fold(0) { a, (_, x) -> a + x }} ${total(wk)} ${texts(wk)}")

    val es = m.entries
    val we = es.withIndex()
    println("entries ${we.fold(0) { a, (i, e) -> a + i + e.key * 10 + e.value }} ${texts(we)}")
    for ((i, e) in we) println("$i ${e.key} ${e.value}")

    val s = mutableSetOf(7)
    val w = s.withIndex()
    print("set ${total(w)} ${texts(w)}")
    s.remove(7)
    s.add(8)
    println(" then ${texts(w)}")

    val arr = arrayOf("a", "b")
    val wa = arr.withIndex()
    val ints = intArrayOf(4, 5)
    val wi = ints.withIndex()
    println("arrays ${texts(wa)} ${wa.count()} ${total(wi)} ${total(wi)}")

    val linked = linkedMapOf("a" to 1, "b" to 2)
    val lv = linked.values
    val lk = linked.keys
    println("linked ${texts(lv.withIndex())} ${texts(lk.withIndex())}")

    val list = mutableListOf(1, 2)
    val c: Collection<Int> = list
    val wc = c.withIndex()
    println("collection ${texts(wc)} ${wc.toList()} ${wc.last()}")
    val nullable: Collection<Int?> = listOf(1, null)
    println("nullable elements ${texts(nullable.withIndex())}")

    var v = m.values
    val wv = v.withIndex()
    v = mapOf(1 to 9).values
    println("var ${texts(wv)} ${texts(v.withIndex())}")

    println("result ${total(valuesOf(m))} ${texts(ofSet(setOf(1)))} ${texts(ofBounded(listOf(3)))} ${texts(Holder(listOf("h")).indexed)}")
    println("bag ${texts(Bag(listOf(7, 8)).withIndex())} deque ${texts(ArrayDeque(listOf(5)).withIndex())}")

    val none: Set<Int>? = if (m.size > 5) setOf(1) else null
    val some: Set<Int>? = if (m.size > 5) null else setOf(1)
    println("null ${none?.withIndex() == null} ${some?.withIndex()?.let { texts(it) }}")

    val f = { x: Collection<Int> -> x.withIndex() }
    println("stored ${listOf(ws, w, f(vs)).map { texts(it) }}")
    val it = vs.withIndex().iterator()
    println("iterator ${it.hasNext()} ${it.next().value} ${it.hasNext()}")
    otherKeys()
}
