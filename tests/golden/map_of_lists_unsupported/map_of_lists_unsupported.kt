// P-764: where a later change could be seen through Kotlin's view of the same map, or something else holds it, a copy would be silently wrong: refused at the use
class Index(val lists: Map<Int, List<String>>)
class Registry<K, V> {
    private val m = mutableMapOf<K, MutableList<V>>()
    fun all(): Map<K, List<V>> = m
}
var kept: MutableList<String> = mutableListOf()

fun pass(m: MutableMap<Int, MutableList<String>>): Map<Int, List<String>> = m
fun <K, V> MutableMap<K, MutableList<V>>.view(): Map<K, List<V>> = this
fun <A, B> nested(m: MutableMap<A, MutableMap<B, MutableList<Int>>>): Map<A, Map<B, List<Int>>> = m
fun maybe(m: MutableMap<Int, MutableList<String>?>?): Map<Int, List<String>?>? = m
fun deep(m: MutableMap<Int, MutableList<MutableList<Int>>>): Map<Int, List<List<Int>>> = m
fun loader(f: () -> MutableMap<Int, MutableList<String>>): () -> Map<Int, List<String>> = f
fun <K> counts(m: MutableMap<K, Int>): Map<K, Int?> = m
fun fill(m: MutableMap<Int, MutableList<String>>) { m[7] = mutableListOf("7") }
fun each(xs: List<String>, f: (String) -> Unit) { for (x in xs) f(x) }

fun changedMap(): Int {
    val m = mutableMapOf(1 to mutableListOf("a"))
    val i = Index(m)
    m[2] = mutableListOf("b")
    return i.lists.size
}

fun changedList(): Int {
    val m = mutableMapOf(1 to mutableListOf("a"))
    val r: Map<Int, List<String>> = m
    m[1]!!.add("b")
    return r[1]!!.size
}

fun heldList(): Int {
    val m = mutableMapOf<Int, MutableList<String>>()
    m[1] = kept
    val r: Map<Int, List<String>> = m
    kept.add("b")
    return r[1]!!.size
}

fun leakedList(): Map<Int, List<String>> {
    val m = mutableMapOf(1 to mutableListOf("a"))
    kept = m[1]!!
    return m
}

fun otherName(): Int {
    val m = mutableMapOf<Int, MutableList<String>>()
    val n = m
    val r: Map<Int, List<String>> = m
    n[1] = mutableListOf()
    return r.size
}

fun inLoop(): List<Map<Int, List<String>>> {
    val out = mutableListOf<Map<Int, List<String>>>()
    val m = mutableMapOf<Int, MutableList<String>>()
    for (i in 1..2) {
        m[i] = mutableListOf()
        out.add(m)
    }
    return out
}

fun finallyChanged(): Map<Int, List<String>> {
    val m = mutableMapOf<Int, MutableList<String>>()
    try {
        return m
    } finally {
        m[1] = mutableListOf("late")
    }
}

fun captured(xs: List<String>): Map<Int, List<String>> {
    val m = mutableMapOf<Int, MutableList<String>>()
    each(xs) { m.getOrPut(it.length) { mutableListOf() }.add(it) }
    return m
}

fun filled(): Map<Int, List<String>> {
    val m = mutableMapOf<Int, MutableList<String>>()
    fill(m)
    return m
}

fun main() {
    println(pass(mutableMapOf()))
}
