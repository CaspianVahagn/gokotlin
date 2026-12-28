// P-789: a member called on a value of a type parameter whose bound fills in `Unit` (`H : Hooks<Unit>`): the arguments and results have the types of the bound
class Box<X>(val v: X)
interface Hooks<T> {
    fun array(fs: Array<() -> T>): Int
    fun list(fs: List<() -> T>): Int
    fun all(vararg fs: () -> T): Int
    fun one(f: () -> T): T
    fun box(b: Box<() -> T>)
    fun made(): Array<() -> T>
    fun listed(): List<() -> T>
}
class Log : Hooks<Unit> {
    override fun array(fs: Array<() -> Unit>): Int { fs.forEach { it() }; return fs.size }
    override fun list(fs: List<() -> Unit>): Int { fs.forEach { it() }; return fs.size }
    override fun all(vararg fs: () -> Unit): Int { fs.forEach { it() }; return fs.size }
    override fun one(f: () -> Unit) = f()
    override fun box(b: Box<() -> Unit>) = b.v()
    override fun made(): Array<() -> Unit> = arrayOf({ println("made") })
    override fun listed(): List<() -> Unit> = listOf({ println("listed") })
}
class Ints : Hooks<Int> {
    override fun array(fs: Array<() -> Int>): Int = fs.sumOf { it() }
    override fun list(fs: List<() -> Int>): Int = fs.size
    override fun all(vararg fs: () -> Int): Int = fs.size
    override fun one(f: () -> Int): Int = f()
    override fun box(b: Box<() -> Int>) = println(b.v())
    override fun made(): Array<() -> Int> = arrayOf({ 1 })
    override fun listed(): List<() -> Int> = listOf({ 2 })
}

fun <H : Hooks<Unit>> bound(h: H) {
    println(h.array(arrayOf({ println("array") })))
    println(h.list(listOf({ println("list") })))
    println(h.all({ println("vararg") }, { println("two") }))
    h.one({ println("one") })
    h.box(Box({ println("box") }))
    h.made()[0]()
    for (f in h.listed()) f()
}
fun <H> two(h: H?): Int? where H : Any, H : Hooks<Unit> = h?.array(arrayOf({ println("nullable") }))
fun <G : Hooks<Unit>, H : G> through(h: H): Int = h.list(listOf({ println("through") }))
fun <E, H : Hooks<E>> any(h: H, f: () -> E): Int = h.array(arrayOf(f, f))
class Holder<H : Hooks<Unit>>(val h: H) { fun go() = h.all({ println("holder") }) }

fun main() {
    bound(Log())
    println(two(Log()))
    println(two<Log>(null))
    println(through<Log, Log>(Log()))
    println(any(Ints()) { 21 })
    println(Holder(Log()).go())
}
