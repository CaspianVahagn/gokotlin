// P-710: the shapes in which a flow body can go on after an exception of `emit`, and the text of the exception that the next `emit` throws.
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
class Boom(m: String) : Exception(m) { override fun toString() = "Boom: $message" }
// the names of the exceptions without their packages, which the JVM prints
fun text(e: Throwable): String = (e.message ?: "").replace(Regex("""[a-z.]+\.([A-Z]\w+Exception)"""), "$1")
suspend fun <T> show(name: String, f: suspend () -> T) {
    println("-- $name")
    try { println("= ${f()}") } catch (e: Exception) { println("threw ${e is IllegalStateException} ${text(e)}|") }
}
suspend fun around(depth: Int, f: suspend () -> Unit) { if (depth > 0) try { f() } finally { println("a$depth") } }
interface Sink { suspend fun put(v: Int) }
class Keep(private val c: FlowCollector<Int>) : Sink { override suspend fun put(v: Int) { try { c.emit(v) } catch (e: Exception) { println("keep ${e is IllegalStateException}") } } }
suspend inline fun quiet(f: () -> Unit) { try { f() } catch (e: Exception) { println("q ${e is IllegalStateException}") } }
suspend fun <T> FlowCollector<T>.gen(v: T, w: T) { try { emit(v) } catch (e: Exception) { println("gen") }; emit(w) }
class M { suspend fun FlowCollector<Int>.ext() { try { emit(1) } catch (e: Exception) { println("ext") } }
  fun all() = flow { ext(); ext(); emit(3) } }
fun main() = runBlocking<Unit> {
    val sw = flow { try { emit(1) } catch (e: Exception) { println("c") }; emit(2) }
    show("plain") { sw.collect { throw Boom("x") } }
    show("lines") { sw.collect { throw Boom("x\ny\n\n  z") } }
    show("lines2") { sw.collect { throw Boom("x\n              y") } }
    val twice = flow { try { emit("a\nb") } catch (e: Exception) { }; try { emit("a\nb") } catch (e: Exception) { println("${text(e)}|") }; try { emit("\n") } catch (e: Exception) { println("${text(e)}|") }; emit("") }
    show("twice") { twice.first() }
    show("npe2") { var s: String? = null; sw.collect { println(s!!.length) } }
    show("retry loop") { flow { var tries = 0; while (true) { try { emit(tries); break } catch (e: Exception) { tries++; println("t$tries"); if (tries > 2) throw e } } }.collect { throw Boom("b") } }
    show("again same flow") { var n = 0; sw.collect { n += it }; sw.collect { n += it }; n }
    show("do while") { flow { var i = 0; do { try { emit(i) } catch (e: Exception) { println("dw") } } while (++i < 3) }.take(1).toList() }
    show("labels") { flow { a@ for (i in 1..3) for (j in 1..2) { try { emit(i * j) } finally { println("f"); continue@a } } }.take(1).toList() }
    show("return finally") { flow { listOf(1, 2, 3).forEach { try { emit(it) } finally { return@forEach } } }.take(1).toList() }
    show("around") { flow { around(1) { emit(1) }; emit(2) }.take(1).toList() }
    show("keep") { flow { val k = Keep(this); k.put(1); k.put(2) }.map { println("m $it"); it }.first() }
    show("object") { flow { val s = object : Sink { override suspend fun put(v: Int) { try { emit(v) } catch (e: Exception) { println("obj ${e is IllegalStateException}") } } }; s.put(1); s.put(2) }.map { println("m $it"); it }.first() }
    show("inline") { flow { quiet { emit(1) }; quiet { emit(2) } }.map { println("m $it"); it }.first() }
    show("gen") { flow { gen("a", "b") }.map { println("m $it"); it }.first() }
    show("ext") { M().all().map { println("m $it"); it }.first() }
    show("collector val") { flow { val c = this; try { c.emit(1) } catch (e: Exception) { println("cv") }; c.emit(2) }.map { println("m $it"); it }.first() }
    show("lambda val") { flow { val e1: suspend (Int) -> Unit = { emit(it) }; try { e1(1) } catch (e: Exception) { println("lv") }; e1(2) }.map { println("m $it"); it }.first() }
    show("lambda val catches") { flow { val e1: suspend (Int) -> Unit = { try { emit(it) } catch (e: Exception) { println("lvc ${e is IllegalStateException}") } }; e1(1); e1(2) }.map { println("m $it"); it }.first() }
    val body: suspend FlowCollector<Int>.() -> Unit = { try { emit(1) } catch (e: Exception) { println("bv") }; emit(2) }
    show("body value") { flow(body).map { println("m $it"); it }.first() }
    show("wrong context timeout") { flow { val r = withTimeoutOrNull(10) { emit(1); 5 }; println("r $r"); emit(2) }.collect { println("got $it"); if (it == 1) delay(100) } }
    show("nested flows") { flow { val inner = flow { try { emit(1) } catch (e: Exception) { println("in") }; emit(2) }; inner.collect { println("n $it"); emit(it) } }.map { println("m $it"); it }.first() }
    show("transform after") { flow { emit(1); emit(2) }.transform { runCatching { emit(it) }; emit(it * 10) }.map { println("m $it"); it }.first() }
    show("if") { flow { var bad = false; try { emit(1) } catch (e: Exception) { bad = true }; if (bad) println("bad") else emit(2) }.map { println("m $it"); it }.first() }
    show("cancel") { coroutineScope { val got = Channel<Unit>(); val j = launch { flow { for (i in 1..3) try { emit(i) } catch (e: Exception) { println("cc ${e is CancellationException}") } }.collect { println("got $it"); got.send(Unit); delay(60_000) } }; got.receive(); j.cancelAndJoin(); println("joined") } }
    show("catch in when") { flow { for (i in 1..2) when { i == 1 -> try { emit(i) } catch (e: Boom) { println("w") }; else -> emit(i) } }.map { println("m $it"); it }.collect { throw Boom("w") } }
    show("callable") { flow { source(this) }.map { println("m $it"); it }.first() }
    show("let") { flow { this.let { c -> try { c.emit(1) } catch (e: Exception) { println("let") }; c.emit(2) } }.map { println("m $it"); it }.first() }
    show("with") { flow { with(listOf(1, 2)) { try { this@flow.emit(this[0]) } catch (e: Exception) { println("with") }; this@flow.emit(this[1]) } }.map { println("m $it"); it }.first() }
}
suspend fun source(c: FlowCollector<Int>) { try { c.emit(1) } catch (e: Exception) { println("src") }; c.emit(2) }
