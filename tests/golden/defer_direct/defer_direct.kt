import gokotlin.concurrent.*
import go.time.newTicker
import go.time.Millisecond
import go.context.background
import go.sync.Mutex

class Box(val ch: Chan<Int>, var other: Chan<Int>) {
    val name = "box"
    private val lock = Mutex()
    var hits = 0
    fun finish() { println("finish $name $hits") }
    fun run() { defer { finish() }; hits++ }
    fun swap() { defer { other.close() }; other = Chan(1) }
    fun own() { defer { ch.close() }; ch.send(1) }
    fun locked(): Int { lock.lock(); defer { lock.unlock() }; hits++; return hits }
    fun twice(): Int = lock.withLock { hits += 2; hits }
}
open class Shape(val n: Int) { open fun bye() { println("shape $n") } }
fun send(ch: Chan<Int>) { defer { ch.close() }; ch.send(1) }
fun tick() { val ticker = newTicker(Millisecond); defer { ticker.stop() }; ticker.c.receive() }
fun cancelIt() { val (ctx, cancel) = background().withCancel(); defer { cancel() }; println(ctx.err() == null) }
fun say(s: String) { println(s) }
fun texts(s: String, n: Int) { defer { say(s) }; defer { say("n=$n") }; defer { say(s + "!") }; println("body") }
fun later(shape: Shape) { defer { shape.bye() }; println("later") }
fun changing() { var s = "a"; defer { say(s) }; s = "b"; println("changing $s") }
fun value(b: Box) { defer { say(b.hits.toString()) }; b.hits = 42 }
fun recovers(): Int { var r = 1; val f = { r = 7 }; defer { f() }; return r }
fun failing(x: Int) { defer { say((10 / x).toString()) }; println("before $x") }
fun nested(xs: List<Int>) { for (x in xs) { defer { say(x.toString()) } } ; println("loop") }
fun main() {
    val c = Chan<Int>(1); send(c); println(c.receive())
    tick(); cancelIt(); texts("t", 3); later(Shape(4)); changing()
    val b = Box(Chan(1), Chan(1)); val old = b.other; b.run(); b.swap(); b.own(); println(b.locked()); println(b.twice()); value(b); println(recovers())
    println(old.tryReceive() == null)
    failing(5); nested(listOf(1, 2)); try { failing(0) } catch (e: ArithmeticException) { println("div") }
}
