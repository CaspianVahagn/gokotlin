// P-450 (MQ-012): the early `return` of an inlined body: the function's own `return` where the body ends the function, `if !c { rest }` elsewhere, a `for { ...; break }`
// only for a return out of a loop, out of a `try` or of a guard with more than one way on.
import go.sync.Mutex
import gokotlin.concurrent.withLock

class Session(var enabled: Boolean) {
    private val lock = Mutex()
    var count = 0

    private inline fun guarded(block: () -> Unit) {
        if (!enabled) return
        block()
    }

    fun run() {
        guarded { count++ }
    }

    fun runThen() {
        guarded { count++ }
        println("then $count")
    }

    fun expression() = guarded { count++ }

    fun locked() {
        lock.withLock {
            if (!enabled) return@withLock
            if (count > 5) return@withLock
            count++
        }
    }

    fun lockedThen() {
        lock.withLock {
            if (!enabled) return@withLock
            count++
        }
        println("after $count")
    }

    fun lockedValue(): Int = lock.withLock {
        if (!enabled) return@withLock -1
        if (count > 5) return@withLock 5
        count++
        count
    }

    fun lockedLocal(): Int {
        val x = lock.withLock {
            if (!enabled) return@withLock -1
            count
        }
        return x + 1
    }

    fun defers() {
        guarded {
            defer { println("deferred") }
            println("guarded")
        }
    }
}

fun session(s: Session) {
    s.run()
    s.runThen()
    s.expression()
    s.locked()
    s.lockedThen()
    println(s.lockedValue())
    println(s.lockedLocal())
    s.defers()
}

class Box(val n: Int)
fun t(s: String): Boolean {
    println("t $s")
    return s.length > 1
}

inline fun pos(n: Int): Int {
    if (n < 0) return -1
    val d = n * 2
    if (d > 10) { println("big"); return 10 }
    return d + 1
}

inline fun find(xs: List<Int>, p: (Int) -> Boolean): Int {
    for (x in xs) { if (p(x)) return x }
    return -1
}

inline fun three(s: String, block: () -> Unit) {
    if (s == "a") return
    println("1")
    if (t(s)) return
    println("2")
    if (s == "c") { println("c"); return } else println("nc")
    block()
}

inline fun wh(n: Int, block: () -> Unit) {
    when (n) { 1 -> return; 2 -> { println("two"); return }; 3 -> println("three"); else -> {} }
    block()
}

inline fun wh2(n: Int, block: () -> Unit) {
    when (n) { 1 -> { println("one"); return }; 2 -> { println("two"); return }; else -> println("other") }
    block()
}

inline fun el(b: Box?, block: (Box) -> Unit) {
    val x = b ?: return
    block(x)
    println("done")
}

inline fun el2(b: Box?): Int {
    val x = b ?: return 0
    val y = if (x.n > 3) x.n else return 1
    return x.n + y
}

inline fun tr(n: Int, block: () -> Unit) {
    try { if (n == 0) return; block() } finally { println("fin") }
    println("after try")
}

inline fun tr2(n: Int): Int {
    try { if (n == 0) return 0; if (n == 1) throw IllegalStateException("x") } catch (e: IllegalStateException) { return 1 }
    return 2
}

inline fun lp(n: Int, block: (Int) -> Unit) {
    for (i in 0..n) { if (i == 2) return; block(i) }
    println("end")
}

inline fun last(n: Int) {
    println("l")
    if (n > 0) return
}

inline fun nested(a: Boolean, b: Boolean, block: () -> Unit) {
    if (a) { if (b) return; println("a only") }
    block()
}

inline fun outer(n: Int, block: () -> Unit) {
    if (n == 0) return
    three("zz") { block() }
    println("outer end")
}

fun f1(n: Int): Int = pos(n)
fun f2(n: Int): Int {
    val x = pos(n)
    return x + pos(n + 1)
}

fun f3(xs: List<Int>): Int = find(xs) {
    it > 2
}

fun f4(s: String) {
    three(s) { println("blk") }
}

fun f5(s: String) {
    three(s) { println("blk") }
    println("f5")
}

fun f6(n: Int) {
    wh(n) { println("w") }
}

fun f7(n: Int) {
    wh(n) { println("w") }
    wh2(n) { println("w2") }
    println("f7")
}

fun f8(b: Box?) {
    el(b) { println(it.n) }
}

fun f9(b: Box?) {
    el(b) { println(it.n) }
    val x = 5
    println(x + el2(b))
}

fun f10(n: Int) {
    tr(n) { println("body") }
    println("f10")
}

fun f11(n: Int) {
    tr(n) { println("body") }
}

fun f12(n: Int): String {
    val r = tr2(n)
    return "r$r"
}

fun f13(n: Int): Int = tr2(n)
fun f14(n: Int) {
    lp(n) { println(it) }
}

fun f15(n: Int) {
    lp(n) { println(it) }
    println("f15")
    last(n)
    println("x")
    last(n)
}

fun f16(a: Boolean, b: Boolean) {
    nested(a, b) { println("blk") }
    println("f16")
}

fun f17(a: Boolean, b: Boolean) {
    nested(a, b) { println("blk") }
}

fun f18(n: Int) {
    outer(n) { println("o") }
    println("f18")
}

fun f19(n: Int) {
    for (i in 0..n) { three("q") { if (i == 1) continue; if (i == 2) break; println("i$i") }; println("loop $i") }
}

fun f20(n: Int): String {
    if (n > 3) return run { if (n > 5) return@run "gt5"; val z = n * 2; "z$z" }
    val q = run { if (n < 0) return "neg"; if (n == 0) return@run "zero"; "pos" }
    return q
}

fun f21(b: Box?): Int {
    val g = { x: Box? -> el(x) { println("lam ${it.n}") } }
    g(b)
    fun loc(y: Box?) { el(y) { println("loc ${it.n}") } }
    loc(b)
    return b?.let { if (it.n > 1) return@let 7; it.n } ?: -5
}

fun f22(n: Int): Long? = run { if (n == 0) return@run null; if (n == 1) return@run 1L; val x = 1; x + 5L }
fun f23(n: Int): Any = run { if (n == 0) return@run "s"; if (n == 1) return@run 1; val x = 1; listOf(x) }
fun f24(n: Int) = with(n) {
    if (this == 0) return@with
    println("w$this")
}

fun f25(xs: List<Int>) {
    xs.forEach { if (it == 1) return@forEach; val sq = it * it; if (sq > 10) return@forEach; println(sq) }
}

fun f26(xs: List<Int>): List<Int> = xs.map { if (it == 1) return@map 0; val sq = it * it; sq }
fun main() {
    session(Session(true))
    session(Session(false))
    for (n in listOf(-1, 0, 1, 2, 3, 6)) { println("== $n"); println(f1(n)); println(f2(n)); f6(n); f7(n); f10(n); f11(n); println(f12(n)); println(f13(n)); f14(n); f15(n); f18(n); f19(n); println(f20(n)); println(f22(n)); println(f23(n)); f24(n) }
    println(f3(listOf(1, 2, 3, 4))); println(f3(listOf(1)))
    for (s in listOf("a", "bb", "b", "c")) { f4(s); f5(s) }
    for (b in listOf(null, Box(1), Box(5))) { f8(b); f9(b); println(f21(b)) }
    for (a in listOf(true, false)) for (b in listOf(true, false)) { f16(a, b); f17(a, b) }
    f25(listOf(1, 2, 3, 4)); println(f26(listOf(1, 2, 3)))
}
