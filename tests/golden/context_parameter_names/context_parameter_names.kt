// P-810: the Go names of contexts: an unnamed one is `_` or named after its type, apart from the names of the program.
class Log(val tag: String = "") { var n = 0; fun add(s: String) { n++; println("$tag$n $s") } }
class HTTPClient(val u: String); class URL(val u: String); class Type(val u: String); class Func; class Error2
context(l: Log) fun work(s: String = "w") { l.add(s) }
context(c: HTTPClient) fun client() = c.u
context(c: URL) fun url() = c.u
context(c: Type) fun type() = c.u
context(s: String) fun str() = s
context(n: Int) fun num() = n
context(xs: List<Int>) fun lst() = xs
context(t: T) fun <T> any1() = "$t"
context(_: Log, _: HTTPClient, _: URL, _: Type, _: String, _: Int, _: List<Int>) fun all(s: String, n: Int) { work(s); println(client() + url() + type() + str() + num() + n + lst()) }
context(_: Log) fun clash(log: Int) { work("$log"); val log1 = 2; println(log1 + log) }
context(_: Log) fun clash2() { val log = 1; work("$log"); for (log in 0..1) work("$log"); run { val log = "x"; work(log) } }
context(_: Log, _: String) fun unused(n: Int) = n
context(_: T) fun <T> gen(): String = any1<T>()
val log = Log("top"); private fun string() = "fn"
context(_: Log) fun top() { work("t"); log.add("u"); println(string()) }
context(_: Log) fun fn() { fun log(): Int { return 5 }; work("${log()}") }
context(x: Int) fun loop(): Int { var s = 0; for (x in 1..x) s += x; return s }
context(x: List<Int>) fun loop2(): Int { var s = 0; for (x in x) s += x; for ((i, x) in x.withIndex()) s += i * x; return s }
context(n: Int) fun shadow(): Int { val n = n + 1; return n }
context(n: Int) fun shadow2(): Int { var n = n; n++; return n + num() }
context(func: Int, type: Int) fun kw(): Int = func + type
context(len: Int) fun pre(xs: List<Int>): Int = len + xs.size
context(fmt: String, strconv: Int) fun imp(): String { println("p"); return "$fmt$strconv" }
context(n: Int) tailrec fun tr(acc: List<() -> Int>, k: Int): List<() -> Int> = if (k == 0) acc else tr(acc + { n + k }, k - 1)
context(_: Int) tailrec fun tr2(k: Int, s: Int): Int = if (k == 0) s else { val int = k; val i = 1; tr2(int - i, s + num()) }
context(ctx: Log) fun ctxName() = ctx.add("ctx")
context(l: Log) fun lambdas() { val g: context(Log) (Int) -> Unit = { n -> work("$n${l.tag}"); val h: context(Log) () -> Unit = { work("h$n"); l.add("outer") }; h(Log("h")) }; g(Log("g"), 1) }
fun main() {
    val l = Log("m")
    with(l) { with(HTTPClient("h")) { with(URL("u")) { with(Type("t")) { with("s") { with(9) { with(listOf(1)) { all("a", 2) } } } } } }
        clash(7); clash2(); with("q") { println(unused(1)) }; top(); fn(); ctxName(); lambdas(); println(gen<Log>() != "") }
    with(4) { println(loop()); println(shadow()); println(shadow2()); println(tr(listOf(), 3).map { it() }); println(tr2(5, 0)); println(pre(listOf(1, 2))) }
    with(listOf(2, 3)) { println(loop2()) }; context(1, 'c') { println(num()) }; with(3) { println(gen<Int>()); println(any1<Int>()) }
    with("f") { with(6) { println(imp()); println(kw()) } }
}
