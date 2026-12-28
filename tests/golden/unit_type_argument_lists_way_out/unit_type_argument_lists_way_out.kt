// P-789: what the messages of `unit_type_argument_lists_unsupported` say to write
class Box<X>(val v: X)
interface Hooks<T> { fun list(fs: List<() -> T>); fun mutable(fs: MutableList<() -> T>); fun lazy(f: Lazy<() -> T>); fun deque(fs: ArrayDeque<() -> T>); fun box(b: Box<() -> T>); fun map(m: Map<Int, () -> T>) }
fun runList(fs: List<() -> Unit>) { for (f in fs) f() }
fun runMutable(fs: MutableList<() -> Unit>) { fs[0]() }
fun runLazy(f: Lazy<() -> Unit>) { f.value() }
fun runDeque(fs: ArrayDeque<() -> Unit>) { for (f in fs) f() }
fun runBox(b: Box<() -> Unit>) { b.v() }
fun runMap(m: Map<Int, () -> Unit>) { m[1]!!() }
class Log : Hooks<Unit> {
    override fun list(fs: List<() -> Unit>) { runList(fs.map<() -> Unit, () -> Unit> { it }) }
    override fun mutable(fs: MutableList<() -> Unit>) { runMutable(fs.map<() -> Unit, () -> Unit> { it }.toMutableList()); val p = { f: () -> Unit -> f(); true }; fs.removeAll { p(it) }; println(fs.size) }
    override fun lazy(f: Lazy<() -> Unit>) { runLazy(lazy { f.value }) }
    override fun deque(fs: ArrayDeque<() -> Unit>) { runDeque(ArrayDeque(fs.map<() -> Unit, () -> Unit> { it })) }
    override fun box(b: Box<() -> Unit>) { runBox(Box<() -> Unit>(b.v)) }
    override fun map(m: Map<Int, () -> Unit>) { runMap(m.mapValues<Int, () -> Unit, () -> Unit> { it.value }) }
}
fun main() {
    val h: Hooks<Unit> = Log()
    val l = listOf({ println("a") })
    h.list(l.map { it })
    h.list(listOf({ println("a2") }))
    h.mutable(mutableListOf({ println("m") }))
    val z = lazy { println("once"); { println("b") } }
    h.lazy(lazy { z.value })
    val d = ArrayDeque(listOf({ println("c") }))
    h.deque(ArrayDeque(d.map { it }))
    val b = Box({ println("d") })
    h.box(Box<() -> Unit>(b.v))
    val m = mapOf(1 to { println("e") })
    h.map(m.mapValues { it.value })
}
