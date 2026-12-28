// P-784: `class Log : Hooks<Unit>` where nothing uses `Hooks` as a type: the overrides keep Kotlin's types (`[]func()`), so an array or list that exists can be given to them and passed on.
interface Hooks<T> {
    fun all(vararg fs: () -> T): Int
    fun named(fs: Array<(String) -> T>)
    fun list(fs: List<() -> T>)
    fun table(m: Map<String, () -> T>, p: Pair<Int, () -> T>, l: Lazy<() -> T>)
    fun one(f: () -> T): T
    fun with(f: (Array<() -> T>) -> Int)
    fun make(): Array<() -> T>
    val kept: List<() -> T>
}
val made: Array<() -> Unit> = arrayOf({ println("made") })
fun runArray(fs: Array<out () -> Unit>) { for (f in fs) f() }
fun runAll(vararg fs: () -> Unit) { for (f in fs) f() }
fun runList(fs: List<() -> Unit>) { for (f in fs) f() }

class Log : Hooks<Unit> {
    override fun all(vararg fs: () -> Unit): Int {
        runArray(fs)
        runAll(*fs)
        val l = mutableListOf<() -> Unit>()
        l.addAll(fs)
        runList(fs.toList())
        return l.size
    }
    override fun named(fs: Array<(String) -> Unit>) { val a = fs; a[0]("n"); fs.forEach { it("e") }; fs[0] = { println("new $it") } }
    override fun list(fs: List<() -> Unit>) { for (f in fs) f(); runList(fs) }
    override fun table(m: Map<String, () -> Unit>, p: Pair<Int, () -> Unit>, l: Lazy<() -> Unit>) { for ((k, f) in m) { println(k); f() }; p.second(); l.value() }
    override fun one(f: () -> Unit) { f() }
    override fun with(f: (Array<() -> Unit>) -> Int) = println(f(made))
    override fun make(): Array<() -> Unit> = made
    override val kept: List<() -> Unit> = listOf({ println("kept") })
}

interface Sub<T> : Take<T>
interface Take<T> { fun take(fs: Array<() -> T>) }
/** An interface of its own with the same member, which is used as a type. */
interface Plain { fun take(fs: Array<() -> Unit>) }
object Obj : Sub<Unit> { override fun take(fs: Array<() -> Unit>) = runArray(fs) }
class Both : Take<Unit>, Plain { override fun take(fs: Array<() -> Unit>) = runArray(fs) }
class Holder { companion object : Take<Unit> { override fun take(fs: Array<() -> Unit>) = runArray(fs) } }
data class Data(val n: Int) : Take<Unit> { override fun take(fs: Array<() -> Unit>) { println(n); runArray(fs) } }
class Ints : Take<Int> { override fun take(fs: Array<() -> Int>) = println(fs.sumOf { it() }) }

/** An interface that is used keeps `func() struct{}`, also where the class has an unused one beside it. */
interface Used<T> { fun use(fs: Array<() -> T>) }
class Mixed : Take<Unit>, Used<Unit> {
    override fun take(fs: Array<() -> Unit>) = runArray(fs)
    override fun use(fs: Array<() -> Unit>) { for (f in fs) f() }
}

fun main() {
    val log = Log()
    val a = arrayOf({ println("a") }, { println("b") })
    println(log.all(*a))
    println(log.all({ println("c") }, *a))
    val n = arrayOf({ s: String -> println("s $s") })
    log.named(n)
    n[0]("after")
    val l = listOf({ println("l") })
    log.list(l)
    log.list(listOf({ println("m") }))
    log.table(mapOf("k" to a[0]), Pair(1, a[1]), lazy { { println("lazy") } })
    log.one(a[0])
    log.with { fs -> fs[0](); fs.size }
    runArray(log.make())
    log.make()[0] = { println("replaced") }
    made[0]()
    runList(log.kept)
    Obj.take(a)
    Both().take(a)
    val p: Plain = Both()
    p.take(a)
    Holder.take(a)
    Data(5).take(a)
    Ints().take(arrayOf({ 1 }, { 2 }))
    Mixed().take(a)
    val u: Used<Unit> = Mixed()
    u.use(arrayOf({ println("used") }))
    val x: Any = log
    if (x is Log) x.list(l)
}
