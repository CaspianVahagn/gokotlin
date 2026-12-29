// P-810: every kind of declaration with context parameters; in Go the contexts are the first parameters.
class Log(val tag: String = "") { var n = 0; fun add(s: String) { n++; println("$tag$n $s") } }
data class V(val a: Int)
context(l: Log) fun work() { l.add("work") }
context(_: Log) fun outer(n: Int) { work(); println(n) }
context(l: Log, s: String, n: List<Int?>) fun <T : Any> T.several(x: T) { l.add("$s$n$x$this") }
context(c: Comparator<T>) fun <T> larger(a: T, b: T): T = if (c.compare(a, b) > 0) a else b
context(l: Log) inline fun around(f: () -> Unit) { l.add("a"); f(); l.add("b") }
context(l: Log) inline fun <reified T> List<Any>.pick(f: (T) -> Unit) { for (x in this) if (x is T) { l.add("pick"); f(x) } }
context(l: Log)
val size: Int get() { l.add("get"); return 1 }
var stored = 0
context(l: Log) var String.mark: Int
    get() = stored
    set(v) { l.add("set $this $v"); stored = v }
context(l: Log) inline val tag2: String get() = l.tag + l.tag
interface Job { context(l: Log) fun run(n: Int); context(l: Log) fun twice(n: Int) { run(n); run(n + 1) }; context(l: Log) val cost: Int }
abstract class Base { context(l: Log) open fun two() { l.add("Base") }; context(l: Log) abstract var level: Int }
class S : Base(), Job {
    context(l: Log) override fun run(n: Int) { l.add("run $n") }
    context(l: Log) override fun two() { super.two(); l.add("S") }
    context(l: Log) override val cost: Int get() { l.add("cost"); return 7 }
    var lv = 1
    context(l: Log) override var level: Int get() { l.add("level"); return lv }
        set(value) { l.add("level=$value"); lv = value }
    companion object { context(l: Log) fun make(): S { l.add("make"); return S() } }
}
class D(j: Job) : Job by j
object O { context(l: Log) fun f(d: Int = 3, s: String = l.tag + d) = l.add("$d$s"); context(l: Log) val p: Int get() = l.n }
enum class E { A { context(l: Log) override fun e() { l.add("A") } }, B; context(l: Log) open fun e() { l.add("E.$name") } }
fun interface Act { context(l: Log) fun go(n: Int) }
class Box<T>(val v: T) { context(c: Comparator<T>) fun max(o: T): T = if (c.compare(v, o) > 0) v else o; context(t: T) fun same() = t == v }
context(l: Log) fun opt(a: Int = 1, b: String = "b$a", vararg xs: Int): Int { l.add("$a$b${xs.size}"); return a + xs.sum() }
context(l: Log) private fun hidden() = l.tag
context(l: Log?) fun maybe() = l?.tag ?: "none"
context(n: Int?) fun nul() = n == null
context(l: Log) fun capture(): () -> Unit = { l.add("cap") }
context(l: Log) fun Log.both(o: Log) = l.tag + this.tag + o.tag
context(f: () -> Int) fun callF() = f()
context(l: Log) fun f() { l.add("ctx") }
fun f(n: Int) { println("plain $n") }
context(l: Log) fun f(s: String) { l.add(s) }
sealed interface Sh; data class Sq(val s: Int) : Sh; data class Ci(val r: Int) : Sh
context(s: Sh) fun area(): Int = when (s) { is Sq -> s.s * s.s; is Ci -> 3 * s.r }
var order = ""
fun mk(s: String): Log { order += s; return Log(s) }
fun side(s: String, n: Int): Int { order += s; return n }
context(a: Log, b: Set<Int>) fun two(x: Int, y: Int) { a.add("${x in b}$y") }
fun main() {
    context(l: Log) fun local(n: Int) { l.add("local $n") }
    val anonymous = context(l: Log) fun(n: Int) { l.add("anonymous $n") }
    with(Log("m")) {
        work(); outer(2); local(1); anonymous(4)
        with("s") { with(listOf<Int?>(1, null)) { 5.several(6) } }
        around { println("m") }
        listOf<Any>(1, "s").pick<String> { println(it) }
        println(size); "k".mark = 4; println("k".mark); "k".mark += 2; "k".mark++; println("k".mark); println(tag2)
        val s = S.make(); s.twice(2); s.two(); println(s.cost); s.level = 3; s.level += 4; println(s.level)
        val b: Base = s; b.two(); b.level--; println(b.level)
        val j: Job = D(s); j.twice(8); println(j.cost)
        O.f(); O.f(4); O.f(s = "x"); println(O.p); E.A.e(); E.B.e(); for (e in E.entries) e.e()
        val a = Act { n -> println("act $n") }; a.go(3)
        val o = object : Act { context(l: Log) override fun go(n: Int) { l.add("obj $n") } }; o.go(1)
        println(opt()); println(opt(2, xs = intArrayOf(1, 2))); println(opt(b = "z")); println(opt(1, "q", 7, 8))
        println(hidden()); println(maybe()); val c = capture(); c(); c(); println(Log("r").both(Log("o")))
        f(); f(3); f("s")
        val list = listOf(1, 2).map { n -> outer(n); n * 2 }; println(list)
    }
    println(with(compareBy<Int> { -it }) { larger(1, 2) }); with(compareBy<Int> { it }) { println(Box(3).max(5)) }; context("q") { println(Box("q").same()) }
    context(null as Log?) { println(maybe()) }; context(null as Int?) { println(nul()) }; context(Sq(3) as Sh) { println(area()) }; context(Ci(2) as Sh) { println(area()) }
    context(mk("p"), setOf(1)) { two(side("x", 1), side("y", 2)) }; println(order); context({ 42 }) { println(callF()) }
}
