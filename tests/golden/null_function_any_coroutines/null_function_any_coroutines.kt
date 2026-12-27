// P-462: a null function value through channels, deferred values, flows and suspend functions; the output is JVM Kotlin's.
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.*
import kotlinx.coroutines.flow.*
fun none(): (() -> Unit)? = null
fun some(): (() -> Unit)? = {}
fun snone(): (suspend (Int) -> Int)? = null
suspend fun gs(f: (suspend (Int) -> Int)?): Any? = f
fun <T> CoroutineScope.src(t: T): ReceiveChannel<Any?> = produce(capacity = 2) { send(t); trySend(t) }
class R(val ch: Channel<Any?>) { suspend fun s(x: (() -> Unit)?) { ch.send(x) } }
suspend fun lam(b: suspend () -> Any?): Any? = b()
fun main() = runBlocking {
    val n = none()
    val sn = snone()
    val a: Any? = sn
    println(a == null)
    println(gs(sn) == null)
    println("$sn")
    val l: List<Any?> = listOf<Any?>(sn, n)
    println(l.all { it == null })
    for (x in src(n)) println(x == null)
    val r = R(Channel(4))
    r.s(n)
    println(r.ch.receive() == null)
    r.ch.trySend(n)
    println(r.ch.tryReceive().getOrNull() == null)
    r.ch.send(n)
    println(r.ch.receiveCatching().getOrNull() == null)
    println(lam { n } == null)
    println(coroutineScope { val q: Any? = n; q } == null)
    println(withTimeoutOrNull(1000) { n } == null)
    val ds = listOf(async<Any?> { n }, async<Any?> { some() })
    println(ds.awaitAll().map { it == null })
    val fl: Flow<Any?> = flow { emit(n); emit(some()) }
    println(fl.toList().map { it == null })
    println(fl.filter { it != null }.toList().size)
    println(fl.first() == null)
    println(flow { emit(n) }.map<(() -> Unit)?, Any?> { it }.toList().map { it == null })
    val c2 = Channel<(() -> Unit)?>(1); c2.send(n)
    val got: Any? = c2.receive()
    println(got == null)
}
