// P-810: function types with context parameters, contextOf and context(..) { }.
class Log(val tag: String = "") { var n = 0; fun add(s: String) { n++; println("$tag$n $s") } }
context(l: Log) fun work(s: String) { l.add("work $s") }
fun once(f: context(Log) () -> Unit) { f(Log("once")) }
val next: context(Log) (Int) -> Int = { work("n$it"); it + 1 }
val mark: (context(Log, List<String>) String.(n: Int) -> Unit)? = { n -> work(this + n + contextOf<List<String>>()) }
val nothing: (context(Log) () -> Unit)? = null
typealias Step = context(Log) (Int) -> Int
fun apply(s: Step, n: Int) = s(Log("ap"), n)
inline fun <R> scope(l: Log, block: context(Log) () -> R): R = block(l)
fun nested(f: (context(Log) () -> Unit) -> Unit) = f { work("nested") }
fun inner(f: context(Log) (context(Log) (String) -> Unit) -> Unit) = f(Log("i")) { work(it) }
class Holder(val run: context(Log) () -> Unit) { val same = run; var h: context(Log) () -> Unit = run; fun go(l: Log) = run(l) }
context(l: Log) inline fun inl(f: context(Log) (Int) -> Unit) { f(l, 2); f(3) }
context(a: A) fun <A> show(): String = "$a"
context(a: A, b: B) inline fun <A, B, R> both(f: (A, B) -> R): R = f(a, b)
fun pick(up: Boolean): Step { if (up) return next; val down: Step = { n -> work("down"); n - 1 }; return down }
fun main() {
    once { println("a") }; once { work("b") }
    println(next(Log("d"), 1)); with(Log("w")) { println(next(2)); mark?.invoke(this, listOf("q"), "r", 3) }
    println(nothing == null); nothing?.invoke(Log())
    println(apply({ it * 2 }, 4)); println(apply({ n -> work("x"); n }, 5)); println(apply(next, 6))
    println(scope(Log("s")) { work("in"); 3 })
    nested { it(Log("n")) }; inner { g -> work("own"); g("given") }
    val steps = listOf<context(Log) () -> Unit>({ println("s1") }, { work("s2") }); steps.forEach { it(Log("l")) }; with(Log("t")) { for (s in steps) s() }
    val hold = Holder { work("h") }; hold.same(Log("1")); hold.h(Log("2")); hold.go(Log("3")); hold.h = { println("new") }; with(Log()) { hold.h(); hold.run() }
    with(Log("inl")) { inl { n -> work("$n") }; inl { inl { println(it) } } }
    val m = mapOf<String, Step>("a" to { it + 10 }, "b" to next); println(m["a"]!!(Log(), 1)); println(m.getValue("b")(Log("m"), 1))
    val any: Any = context(l: Log) fun(n: Int): Int { l.add("any"); return n }; println(any != null)
    context(5) { println(show<Int>()); println(show<Any>()) }; context(1, "z") { println(both<Int, String, String> { a, b -> b + a }) }
    println(context(Log("c")) { work("block"); contextOf<Log>().n })
    context(1, "2", 3.5, 'c', true, listOf(6)) { println("${contextOf<Int>()}${contextOf<String>()}${contextOf<Double>()}${contextOf<Char>()}${contextOf<Boolean>()}${contextOf<List<Int>>()}") }
    context(1, "2", 3L) { println(contextOf<Int>() + contextOf<Long>()) }; context(1, 'a', "b", 2L) { println(contextOf<Char>()) }; context(1, 'a', "b", 2L, 1.5) { println(contextOf<Double>()) }
    println(pick(true)(Log(), 1)); println(pick(false)(Log("p"), 1))
    val r = runCatching { context(Log("e")) { work("throw"); error("boom") } }; println(r.exceptionOrNull()?.message)
    fun early(): Int { context(Log("r")) { work("ret"); return 4 } }; println(early())
}
