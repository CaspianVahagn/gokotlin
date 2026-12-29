// P-801: context parameters are reported at their declaration, once: calls, references and `contextOf` of such a function give no errors of their own beyond a hint.
class Log { fun add(s: String) = println(s) }
data class V(val a: Int)

context(l: Log) fun work() { l.add("x") }
context(_: Log) fun outer(n: Int) { work(); println(n) }
context(l: Log, s: String, n: List<Int?>) fun <T : Any> T.several(x: T) { l.add(s + n + x) }
context(c: Comparator<T>) fun <T> larger(a: T, b: T): T = if (c.compare(a, b) > 0) a else b
context(l: Log) operator fun V.plus(o: V): V { l.add("+"); return V(a + o.a) }
context(l: Log) inline fun around(f: () -> Unit) { l.add("a"); f(); l.add("b") }
context(l: Log) suspend fun later() { l.add("later") }

context(l: Log)
val size: Int get() { l.add("get"); return 1 }
context(l: Log) var String.mark: Int
    get() = 1
    set(v) { l.add("set $v") }

interface Job { context(l: Log) fun run(n: Int) }
abstract class Base { context(l: Log) open fun two() { l.add("Base") } }
class S : Base(), Job {
    context(l: Log) override fun run(n: Int) { l.add("run $n") }
    context(l: Log) override fun two() { super.two(); l.add("S") }
    companion object { context(l: Log) fun make(): S = S() }
}
fun interface Act { context(l: Log) fun go(n: Int) }
context(l: Log) class Holder

// a name is missing (the form of older Kotlin versions)
context(Log) fun old() { println("old") }

// `@Suppress` does not turn an unsupported construct on
@Suppress("CONTEXT_PARAMETERS_NOT_SUPPORTED") context(l: Log) fun quiet() { l.add("q") }

fun main() {
    context(l: Log) fun local(n: Int) { l.add("local $n") }
    val anonymous = context(l: Log) fun(n: Int) { l.add("anonymous $n") }
    work()
    with(Log()) {
        work()
        local(1)
        println(V(1) + V(2))
        S().run(2)
        listOf(1).forEach(::outer)
    }
    val f = ::work
    f()
    println(::work.name)
    context(Log()) { work() }
    println(contextOf<Log>())
}
