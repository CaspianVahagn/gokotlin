// P-789: a list, a map, a `Lazy`, an `ArrayDeque` or an object with functions that exists does not go where a declaration has `() -> T`, nor back: Go has two types. The ways out are in `unit_type_argument_lists_way_out`.
class Box<X>(val v: X)
interface Hooks<T> { fun list(fs: List<() -> T>); fun mutable(fs: MutableList<() -> T>); fun lazy(f: Lazy<() -> T>); fun deque(fs: ArrayDeque<() -> T>); fun box(b: Box<() -> T>); fun map(m: Map<Int, () -> T>) }
fun runList(fs: List<() -> Unit>) { for (f in fs) f() }
fun runMutable(fs: MutableList<() -> Unit>) { fs[0]() }
fun runLazy(f: Lazy<() -> Unit>) { f.value() }
fun runDeque(fs: ArrayDeque<() -> Unit>) { for (f in fs) f() }
fun runBox(b: Box<() -> Unit>) { b.v() }
fun runMap(m: Map<Int, () -> Unit>) { m[1]!!() }
class Log : Hooks<Unit> {
    override fun list(fs: List<() -> Unit>) { runList(fs) }
    override fun mutable(fs: MutableList<() -> Unit>) { runMutable(fs); val p = { f: () -> Unit -> f(); true }; fs.removeAll(p) }
    override fun lazy(f: Lazy<() -> Unit>) { runLazy(f) }
    override fun deque(fs: ArrayDeque<() -> Unit>) { runDeque(fs) }
    override fun box(b: Box<() -> Unit>) { runBox(b) }
    override fun map(m: Map<Int, () -> Unit>) { runMap(m) }
}
fun main() {
    val h: Hooks<Unit> = Log()
    val l = listOf({ println("a") })
    h.list(l)
    val z = lazy { { println("b") } }
    h.lazy(z)
    val d = ArrayDeque(listOf({ println("c") }))
    h.deque(d)
    val b = Box({ println("d") })
    h.box(b)
    val m = mapOf(1 to { println("e") })
    h.map(m)
}
