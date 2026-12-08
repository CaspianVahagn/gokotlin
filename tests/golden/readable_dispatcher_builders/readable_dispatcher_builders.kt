// P-141 (Q485): launch(Dispatchers.X) { } and async(Dispatchers.X) { } (the context is ignored) hand the block over as a func literal, like launch { }.
import kotlinx.coroutines.*

fun main() = runBlocking {
    val a = async(Dispatchers.Default) { "default" }
    launch(Dispatchers.Unconfined) { println("unconfined launch") }.join()
    val b = launch(Dispatchers.IO) { println("io launch") }
    b.join()
    println(a.await())
    val c = async { 7 }
    println(c.await())
}
