// P-801: what the diagnostics of context parameters say to write instead.
class Log { fun add(s: String) = println(s) }
data class V(val a: Int)

fun work(l: Log) { l.add("x") }
fun outer(p1: Log, n: Int) { work(p1); println(n) }
fun <T : Any> T.several(l: Log, s: String, n: List<Int?>, x: T) { l.add(s + n + x + this) }
fun <T> larger(c: Comparator<T>, a: T, b: T): T = if (c.compare(a, b) > 0) a else b
fun V.plus(l: Log, o: V): V { l.add("+"); return V(a + o.a) }
inline fun around(l: Log, f: () -> Unit) { l.add("a"); f(); l.add("b") }

fun size(l: Log): Int { l.add("get"); return 1 }
fun String.mark(l: Log): Int { l.add("mark"); return length }
fun String.setMark(l: Log, v: Int) { l.add("$this $v") }

interface Job { fun run(l: Log, n: Int) }
abstract class Base { open fun two(l: Log) { l.add("Base") } }
class S : Base(), Job {
    override fun run(l: Log, n: Int) { l.add("run $n") }
    override fun two(l: Log) { super.two(l); l.add("S") }
}
fun interface Act { fun go(l: Log, n: Int) }
class Holder(l: Log, val run: (Log) -> Unit) { init { l.add("Holder") } }

typealias Step = (Log, Int) -> Int
fun apply(s: Step, n: Int) = s(Log(), n)
val next: (Log, Int) -> Int = { _, n -> n + 1 }
val mark: (String.(Log, n: Int) -> Unit)? = { l, n -> l.add(this + n) }
inline fun <R> scope(l: Log, block: (Log) -> R): R = block(l)

fun main() {
    val log = Log()
    fun local(l: Log, n: Int) { l.add("local $n") }
    val anonymous = fun(l: Log, n: Int) { l.add("anonymous $n") }
    work(log)
    outer(log, 3)
    1.several(log, "s", listOf(1, null), 2)
    println(larger(compareBy<Int> { -it }, 1, 2))
    println(V(1).plus(log, V(2)))
    around(log) { println("m") }
    println(size(log))
    "k".setMark(log, "abc".mark(log))
    val job: Job = S()
    job.run(log, 2)
    S().two(log)
    Act { l, n -> l.add("act $n") }.go(log, 5)
    Holder(log) { l -> l.add("h") }.run(log)
    local(log, 1)
    anonymous(log, 1)
    val f = ::work
    f(log)
    println(apply({ _, n -> n * 2 }, 4))
    println(next(log, 1))
    mark?.invoke("m", log, 7)
    println(scope(log) { l -> l.add("in"); 3 })
    with(log) { add("with"); work(this) }
}
