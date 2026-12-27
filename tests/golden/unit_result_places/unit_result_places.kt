// P-662: the same for a function that comes from an if, an elvis, a when, an inlined function, a list, a map or a local function, and a labelled return in a try.

fun <T> run2(f: () -> T): T = f()
fun <T> optf(f: (() -> T)?): Int { if (f == null) return 0; f(); return 1 }
inline fun <T> keep(noinline f: () -> T): T = f()
inline fun <T> via(noinline f: () -> T): T = run2(f)
inline fun <T> cross(crossinline f: () -> T): T = run2 { f() }
inline fun <T> plainInl(f: () -> T): T { println("in"); return f() }
fun f() { println("f") }
fun cond(): Boolean { println("cond"); return true }
class Cell<T>(var cb: (() -> T)?, val k: Int = 0) { fun has() = cb != null; fun fire(): Int { val c = cb; if (c != null) c(); return k } }
class Reg<T> { private val fs = mutableListOf<() -> T>(); fun add(f: () -> T): Reg<T> { fs.add(f); return this }; fun all(): List<T> = fs.map { it() }; operator fun invoke(f: () -> T): T = f(); operator fun plusAssign(f: () -> T) { fs.add(f) } }
interface Src<T> { fun each(f: (T) -> T): Int }
fun <T> pick(c: Boolean, a: () -> T, b: () -> T): () -> T = if (c) a else b
fun <A, B> compose(a: () -> A, b: (A) -> B): () -> B = { b(a()) }
fun <T> List<Int>.eachDo(f: (Int) -> T): Int { for (x in this) f(x); return size }
fun <T> timed(name: String, block: () -> T): T { println("start $name"); try { return block() } finally { println("end $name") } }
fun main() {
    val v = { println("v") }
    var w: () -> Unit = { println("w") }
    val n: (() -> Unit)? = null
    val nn: (() -> Unit)? = if (cond()) v else null
    run2(if (cond()) v else ::f)
    run2(if (!cond()) { { println("a") } } else { { println("b") } })
    run2(n ?: v); run2(nn ?: v); run2(when { cond() -> w; else -> v })
    run2(run { println("arg"); v })
    println(optf(n)); println(optf(nn)); println(optf(v)); println(optf<Unit>(null))
    if (nn != null) run2(nn)
    nn?.let { run2(it) }
    keep { println("keep") }; keep(v); via { println("via") }; via(v); cross { println("cross") }; println(plainInl { println("inl") })
    val c = Cell({ println("cb") }); println(c.has()); println(c.fire()); c.cb = { println("cb2") }; c.fire(); c.cb = v; c.fire(); c.cb = n; println(c.fire()); c.cb = nn; c.fire(); c.cb?.invoke(); val cb = c.cb; cb?.invoke(); println(cb == null)
    val r = Reg<Unit>(); r.add { println("r1") }.add(v).add(::f); r += { println("r2") }; r { println("inv") }; println(r.all().size)
    val p = pick(cond(), { println("pa") }, v); p(); run2(p); run2(pick(false, v, ::f))
    val q = compose({ 3 }) { println(it) }; q(); val q2 = compose(v) { u -> println(u); u.toString().length }; println(q2())
    println(listOf(1, 2).eachDo { println("d$it") }); listOf(1, 2).eachDo { if (it == 1) return@eachDo; println("e$it") }
    timed("a") { println("body") }; timed("b") { for (i in 1..3) { try { if (i == 2) return@timed; println(i) } finally { println("fin$i") } }; println("never") }
    try { timed("c") { if (cond()) throw IllegalStateException("x"); println("no") } } catch (e: IllegalStateException) { println("caught ${e.message}") }
    var k = 0
    run2 { k++ }; run2 { k += 2 }; println(k); val z: Unit = run2 { k = 7 }; println(k); println(z)
    w = { println("w2") }; run2(w)
    for (x in 1..2) run2 { if (x == 1) println("one") else println("two") }
    val lams = listOf<() -> Unit>({ println("l1") }, v); for (l in lams) run2(l); lams.forEach { run2(it) }; run2(lams[0])
    val m = mapOf("a" to v); run2(m["a"]!!); run2(m.getValue("a"))
    fun local() { println("local$k") }
    run2(::local); run2 { local() }; run2 { run { println("nested run"); if (k == 7) return@run2 }; println("no") }
}
