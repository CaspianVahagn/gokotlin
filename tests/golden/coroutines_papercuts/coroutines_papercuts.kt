// P-135: coroutine papercuts: joinAll of a list of Deferred (Q259), the multiplatform CancellationException alias (Q261), currentCoroutineContext as a
// plain value (Q264), Mutex(locked) (Q267), async of Nothing (Q279), package-level names ctx and context (Q254), a suspend function value used at a wider type (Q256)
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.*
import kotlin.coroutines.cancellation.CancellationException

open class Animal(val n: String)
class Dog(n: String) : Animal(n)

suspend fun show(a: Animal): Int {
    delay(1)
    println(a.n)
    return 1
}

suspend fun applyTo(f: suspend (Dog) -> Any, d: Dog): Any = f(d)

class Boom : Exception("boom")

private fun ctx(n: Int): Int = n * 2

private fun context(n: Int): Int = n + 100

suspend fun useBoth(): Int = ctx(3) + context(1)

fun main() = runBlocking {
    val ds: List<Deferred<Int>> = listOf(async { 1 }, async { 2 }, async { 3 })
    ds.joinAll()
    println(ds.awaitAll())
    val a4 = async { 4 }
    val a5 = async { 5 }
    joinAll(a4, a5)
    println(a4.await() + a5.await())

    val started = Channel<Unit>()
    val job = launch {
        try {
            started.send(Unit) // P-846: a job that is cancelled before it has started never runs
            awaitCancellation()
        } catch (e: CancellationException) {
            println("cancelled")
            throw e
        }
    }
    started.receive()
    job.cancelAndJoin()
    println(currentCoroutineContext().isActive)

    val m = Mutex(true)
    println("locked=" + m.isLocked)
    m.unlock()
    println("locked=" + m.isLocked)
    println(Mutex().isLocked)

    supervisorScope {
        val d = async { delay(5); throw Boom() }
        try {
            d.await()
        } catch (e: Boom) {
            println("caught " + e.message)
        }
    }
    println(useBoth())

    val f: suspend (Animal) -> Int = { a -> show(a) }
    println(applyTo(f, Dog("rex")))
}
