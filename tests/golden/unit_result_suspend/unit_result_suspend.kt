// P-662: the same for suspending lambdas.

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
suspend fun <T> retry(n: Int, f: suspend () -> T): T { for (i in 1 until n) { try { return f() } catch (e: Exception) { println("again " + e.message) } }; return f() }
suspend fun <T> withS(f: suspend (Int) -> T): T = f(2)
suspend fun tick() { delay(1); println("tick") }
class S<T>(val f: suspend () -> T) { suspend fun go(): T = f() }
fun <T> blocking(f: suspend CoroutineScope.() -> T): T = runBlocking { f() }
fun main() = runBlocking {
    var n = 0
    retry(3) { n++; if (n < 2) throw IllegalStateException("e$n"); println("ok") }
    retry(2) { delay(1); if (n > 0) return@retry; println("no") }
    withS { delay(1); println(it) }
    val v: suspend () -> Unit = { println("v") }
    retry(1, v)
    val s = S { tick() }; s.go(); s.f(); val sf = s.f; sf()
    blocking { launch { println("l") }.join() }
    val d = async { println("as") }; d.await(); println(d.await())
    withTimeout(1000) { println("wt") }
    println(coroutineScope { println("cs") })
    flow { emit(1); emit(2) }.map { println(it) }.collect { println(it) }
    withContext(Dispatchers.Default) { println("wc") }
    println(awaitAll(async { println("one") }))
    retry(1) { coroutineScope { println("in cs") } }
}
