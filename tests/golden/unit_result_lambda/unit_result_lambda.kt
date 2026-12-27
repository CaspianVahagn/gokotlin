// P-662: a lambda or function value without a result where a function type with a type parameter as its result is expected (func() struct{}).

fun <T> run2(f: () -> T): T = f()
fun <T> run3(n: Int, f: (Int) -> T): List<T> { val out = ArrayList<T>(); for (i in 1..n) out.add(f(i)); return out }
fun <T> two(a: () -> T, b: () -> T): T { a(); return b() }
fun <T> all(vararg fs: () -> T): Int { for (f in fs) f(); return fs.size }
fun <T> opt(f: (() -> T)?): String { if (f == null) return "null"; f(); return "f" }
fun plain(f: () -> Unit) { f() }
fun f() { println("f") }
fun g(x: Int) { println("g$x") }
fun d(x: Int = 7) { println("d$x") }
fun num(): Int { println("num"); return 4 }
fun <T> (() -> T).twice(): T { this(); return this() }
var count = 0
fun make(): () -> Unit { println("make"); return { println("made") } }
class C(val n: Int) { fun m() { println("m$n") }; fun <T> with(f: (C) -> T): T = f(this); fun go() { run2 { println("in $n") }; run2(::m) } }
fun cond() = count >= 0
fun main() {
    run2 { println("x") }
    val u = run2 { println("u") }
    println(u)
    println(run2 { println("p") })
    println("t ${run2 { println("q") }}")
    run2 { }
    run2 { if (cond()) return@run2; println("no") }
    run2 { if (count > 5) println("big") }
    run2 { count = 3 }
    run2 { count += 1 }
    run2 { count++ ; Unit }
    run2 { when (count) { 1 -> println("1"); 5 -> println("5"); else -> println("e") } }
    run2 { for (i in 1..2) { if (i == 2) return@run2; println(i) } }
    println(run3(2) { println("i$it") })
    println(run3(2) { if (it == 1) return@run3 Unit; println("i$it") }.size)
    println(run3(2, ::g))
    run2(::f)
    run2<Unit> { num() }
    val v = { println("v") }
    run2(v)
    run2(make())
    two(v, ::f)
    two({ println("a") }) { println("b") }
    println(all({ println("1") }, v, ::f))
    println(all<Unit>())
    println(opt<Unit>(null)); println(opt { println("o") }); println(opt(v))
    run2(::d)
    val dd: () -> Unit = ::d
    run2(dd)
    v.twice(); { println("tw") }.twice()
    run2 { run2 { println("nested") } }
    run2 { run2 { run2 { if (cond()) return@run2; println("no") } ; println("after") } }
    val c = C(3); c.with { println(it.n) }; c.go(); run2(c::m); run2(C(4)::m)
    c.with(C::m)
    try { run2 { if (cond()) throw IllegalStateException("boom"); println("no") } } catch (e: IllegalStateException) { println(e.message) }
    run2 { try { println("try"); if (cond()) return@run2; println("no") } catch (e: Exception) { println("c") } finally { println("fin") } }
    run2 { try { error("bad") } catch (e: Exception) { println("caught " + e.message) } }
    run2 { try { error("bad") } catch (e: Exception) { if (cond()) return@run2; println("caught " + e.message) }; println("no") }
    try { run2 { error("x") } } catch (e: Exception) { println(e.message) }
    try { run2 { TODO("later") } } catch (e: Throwable) { println(e.message) }
    var w = { println("w1") }
    val r = run3(2) { w() ; w = { println("w2") } }
    println(r.size)
    plain { println("plain") }
    run { println("inlined") }
    println(listOf(1).map { println(it) })
    val k = if (cond()) run2 { println("k") } else Unit
    println(k)
    val any: Any = run2 { println("any") }
    println(any)
    println(run2 { println("e") } == Unit)
}
