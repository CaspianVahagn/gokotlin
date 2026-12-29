// P-810: suspend functions: Go's ctx is in front of the contexts.
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.*
class Log(val tag: String = "") { var n = 0; fun add(s: String) { n++; println("$tag$n $s") } }
context(l: Log) suspend fun work(n: Int): Int { delay(1); l.add("w$n"); return n + 1 }
context(_: Log) suspend fun outer(n: Int): Int = coroutineScope { val a = async { work(n) }; a.await() + 1 }
val s: suspend context(Log) (Int) -> Int = { work(it) }
suspend fun once(f: suspend context(Log) () -> Unit) { f(Log("once")) }
interface Job2 { context(l: Log) suspend fun run(n: Int): Int }
class J : Job2 { context(l: Log) override suspend fun run(n: Int): Int { delay(1); l.add("run"); return n * 2 } }
context(scope: CoroutineScope, l: Log) fun launchIt(n: Int) = scope.launch { l.add("launch$n") }
context(ctx: Log) suspend fun named(): Int { delay(1); ctx.add("named"); return ctx.n }
context(_: CoroutineScope) suspend fun unnamed(): Int { val d = contextOf<CoroutineScope>().async { delay(1); 5 }; return d.await() }
context(c: SendChannel<Int>) suspend fun produceAll() { for (i in 1..3) c.send(i); c.close() }
fun main() = runBlocking {
    with(Log("m")) { println(work(1)); println(outer(4)); println(s(6)); println(J().run(4)); launchIt(3).join(); println(named()) }
    once { println(work(9)) }
    println(unnamed()); val ch = Channel<Int>(3); context(ch) { produceAll() }; for (x in ch) println(x)
    val r = context(Log("b")) { delay(1); work(3) }; println(r); println(s(Log("d"), 2))
    withContext(Dispatchers.Default) { context(Log("wc")) { println(work(0)) } }
}
