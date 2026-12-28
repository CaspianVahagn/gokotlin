// P-789: an override with `T` = `Unit` whose interface is used as a type reads lists, maps, a `Lazy`, an `ArrayDeque` and objects of the program with functions; they are `func() struct{}` in Go, and a `func()` where Kotlin asks for one.
class Box<X>(val v: X) { var w: X = v; fun get(): X = v }

interface Hooks<T> {
    fun list(fs: List<() -> T>)
    fun mutable(fs: MutableList<() -> T>)
    fun collection(fs: Collection<() -> T>, more: Iterable<() -> T>)
    fun deque(fs: ArrayDeque<() -> T>)
    fun map(fs: Map<String, () -> T>, ms: MutableMap<String, () -> T>)
    fun lazy(f: Lazy<() -> T>)
    fun box(b: Box<() -> T>)
    fun nested(fs: List<List<(Int) -> T>>, maybe: List<() -> T>?, holes: List<(() -> T)?>)
    fun make(): List<() -> T>
    var kept: MutableList<() -> T>
}

fun run1(f: () -> Unit) = f()
fun <T> each(fs: List<() -> T>) { for (f in fs) f() }

class Log : Hooks<Unit> {
    override fun list(fs: List<() -> Unit>) {
        for (f in fs) f()
        fs[0]()
        run1(fs[1])
        println(fs.size)
        fs.forEachIndexed { i, f -> print("$i "); f() }
        val first = fs.first()
        first()
        run1(first)
        val alias = fs
        println(alias.map { it(); 1 })
        each(fs)
        val i = fs.iterator()
        while (i.hasNext()) { val f = i.next(); run1(f) }
        val plain: List<() -> Unit> = fs.map { it }
        plain.last()()
        val (a, b) = fs
        a()
        b()
        for (f in fs.sortedBy { run1(it); 1 }) f()
        val later = { for (f in fs) f() }
        later()
    }
    override fun mutable(fs: MutableList<() -> Unit>) {
        val added = { println("added") }
        fs.add(added)
        fs += { println("plus") }
        fs[0] = fs[1]
        for (f in fs) f()
        fs.removeAt(0)()
        println(fs.size)
        fs.removeAll { it(); true }
        println(fs.size)
    }
    override fun collection(fs: Collection<() -> Unit>, more: Iterable<() -> Unit>) {
        println(fs.size)
        for (f in fs) run1(f)
        more.forEach { it() }
        val l = ArrayList<() -> Unit>()
        for (f in more) l.add(f)
        l[0]()
    }
    override fun deque(fs: ArrayDeque<() -> Unit>) {
        fs.addLast({ println("last") })
        for (f in fs) run1(f)
        while (fs.isNotEmpty()) fs.removeFirst()()
    }
    override fun map(fs: Map<String, () -> Unit>, ms: MutableMap<String, () -> Unit>) {
        fs["k"]?.invoke()
        println(fs["z"] == null)
        for ((k, f) in fs) { print("$k "); f() }
        for (f in fs.values) run1(f)
        fs.forEach { (k, f) -> print("$k "); f() }
        ms["j"] = { println("j") }
        ms["j"]!!()
        run1(ms.getValue("k"))
    }
    override fun lazy(f: Lazy<() -> Unit>) { f.value(); val g = f.value; run1(g) }
    override fun box(b: Box<() -> Unit>) { b.v(); b.w = { println("w") }; run1(b.w); b.get()() }
    override fun nested(fs: List<List<(Int) -> Unit>>, maybe: List<() -> Unit>?, holes: List<(() -> Unit)?>) {
        for (l in fs) for (f in l) f(l.size)
        if (maybe != null) for (f in maybe) f()
        println(maybe?.size)
        for (f in maybe ?: return) f()
        for (f in holes) f?.invoke()
    }
    override fun make(): List<() -> Unit> = listOf({ println("made") })
    override var kept: MutableList<() -> Unit> = mutableListOf({ println("kept") })
}

fun main() {
    val h: Hooks<Unit> = Log()
    h.list(listOf({ println("a") }, { println("b") }))
    h.mutable(mutableListOf({ println("c") }, { println("d") }))
    h.collection(listOf({ println("e") }), listOf({ println("f") }))
    h.deque(ArrayDeque(listOf({ println("g") })))
    h.map(mapOf("k" to { println("h") }), mutableMapOf("k" to { println("i") }))
    h.lazy(lazy { println("once"); { println("lazy") } })
    h.box(Box({ println("v") }))
    h.nested(listOf(listOf({ n: Int -> println(n) })), listOf({ println("maybe") }), listOf({ println("o") }, null))
    h.nested(emptyList(), null, listOf(null))
    for (f in h.make()) f()
    run1(Log().make()[0])
    h.kept.add({ println("more") })
    h.kept.forEach { it() }
}
