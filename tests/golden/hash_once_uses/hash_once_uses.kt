// P-876: `getOrPut`, `put` and `remove` of keys with an own hashCode in lambdas, branches, classes, sequences and with values of every kind.
var log = ""
interface Id { val n: Int }
class K(override val n: Int) : Id {
    override fun hashCode(): Int { log += "h$n "; return n % 7 }
    override fun equals(other: Any?) = other is K && other.n == n
    override fun toString() = "K$n"
}
sealed interface Node { data class Leaf(val k: K) : Node; data class Pair2(val a: Node, val b: Node) : Node }
fun show(name: String, v: Any?) { println("$name $v [$log]"); log = "" }
class Interner { private val seen = HashMap<Node, Node>(); fun of(n: Node): Node = seen.getOrPut(n) { n }; val size get() = seen.size }
class Counter<T>(val m: MutableMap<K, T>) { fun orPut(k: K, t: T) = m.getOrPut(k) { t }; fun set(k: K, t: T) = m.put(k, t) }
inline fun <V> MutableMap<K, V>.update(k: K, f: (V?) -> V): V? { val old = this[k]; return put(k, f(old)) }
fun main() {
    val a = K(1); val b = K(2); val m = mutableMapOf<K, Int>(); val flag = m.isEmpty()
    with(m) { getOrPut(a) { 1 } }; show("with", m)
    run { m.getOrPut(b) { 2 } }; show("run", m)
    if (flag) m.getOrPut(K(3)) { 3 } else m.put(K(3), 4)
    show("if", m)
    when { flag -> m.getOrPut(K(4)) { 4 }; else -> m.remove(a) }; show("when", m)
    m.apply { getOrPut(K(5)) { 5 } }.also { it.getOrPut(K(5)) { 6 } }; show("apply", m)
    a.let { m.getOrPut(it) { 9 } }; listOf(a, b).forEach { m.getOrPut(it) { 7 } }; show("each", m)
    try { m.getOrPut(K(6)) { 6 } } finally { m.remove(K(6)) }; show("try", m)
    val g: () -> Unit = { m.getOrPut(a) { 1 } }; g(); val h = { m.getOrPut(a) { 1 } }; show("lambda", h())
    println(listOf(a, b).sumOf { m.getOrPut(it) { 0 } })
    show("sum", "")
    val i = Interner(); val x = i.of(Node.Pair2(Node.Leaf(a), Node.Leaf(b)))
    show("intern", i.of(Node.Pair2(Node.Leaf(K(1)), Node.Leaf(K(2)))) === x)
    show("size", i.size)
    val c = Counter(mutableMapOf<K, String>())
    show("counter", c.orPut(a, "x"))
    show("counter", c.orPut(a, "y"))
    show("counter", c.set(a, "z")); val cn = Counter(mutableMapOf<K, Int?>())
    show("counter", cn.orPut(a, null))
    show("counter", cn.orPut(a, 1))
    show("counter", cn.set(a, null))
    show("counter", cn.set(a, 3))
    show("update", m.update(a) { (it ?: 0) + 1 })
    show("update", m.update(K(50)) { (it ?: 0) + 1 })
    val s = sequence { for (q in 1..3) yield(m.getOrPut(K(q + 60)) { q } + (m.put(K(q + 60), 0) ?: -1)) }; show("sequence", s.toList())
    val ids = mutableMapOf<Id, MutableSet<Id>>(); ids.getOrPut(a) { mutableSetOf() }.add(b); ids.getOrPut(a) { mutableSetOf() }.add(b)
    show("ids", ids)
    show("ids", ids.remove(a)?.size)
    show("ids", ids.remove(a)?.size)
    val fns = mutableMapOf<K, () -> Int>()
    show("fn", fns.getOrPut(a) { { 4 } }())
    show("fn", fns.put(a) { 5 }?.invoke())
    show("fn", fns.remove(a)!!())
    val arr = mutableMapOf<K, IntArray>(); arr.getOrPut(a) { IntArray(2) }[1] += 3; arr.getOrPut(a) { IntArray(2) }[1] += 3; show("array", arr[a]!!.toList())
    show("array", arr.put(a, IntArray(0))?.size)
    show("array", arr.put(a, IntArray(1))?.size)
    show("array", arr.remove(a)?.size)
    val ints = mutableMapOf(1 to 2)
    show("ints", ints.put(1, 3))
    show("ints", ints.remove(1))
    show("ints", ints.getOrPut(1) { 4 })
    val groups = listOf(a, b, K(1)).groupBy { it.n % 2 == 0 }; show("bool", groups); val nested = listOf(a, b, K(1)).groupBy({ it }) { k -> listOf(1, 2).groupBy { K(it) }.size + k.n }; show("nested", nested)
}
