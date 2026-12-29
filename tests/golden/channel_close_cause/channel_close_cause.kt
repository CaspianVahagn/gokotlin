// P-787: close(cause): receivers get the buffer, then the cause; the first close decides
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.*

class Broken(message: String) : RuntimeException(message)

fun <E> show(r: ChannelResult<E>): String = "success=${r.isSuccess} closed=${r.isClosed} value=${r.getOrNull()} exception=${r.exceptionOrNull()?.message}"

suspend fun thrown(name: String, block: suspend () -> Unit) {
    try {
        block()
        println("$name: nothing thrown")
    } catch (e: Broken) {
        println("$name: Broken ${e.message}")
    } catch (e: ClosedSendChannelException) {
        println("$name: ClosedSendChannelException ${e.message}")
    } catch (e: ClosedReceiveChannelException) {
        println("$name: ClosedReceiveChannelException ${e.message}")
    }
}

suspend fun withCause() {
    val ch = Channel<String>(3)
    ch.send("a")
    println("${ch.close(Broken("x"))} ${ch.close(Broken("y"))} ${ch.close()}")
    println(show(ch.receiveCatching()))
    println(show(ch.receiveCatching()))
    println(show(ch.tryReceive()))
    println(show(ch.trySend("b")))
    thrown("receive") { ch.receive() }
    thrown("for") { for (s in ch) println(s) }
    thrown("consumeEach") { ch.consumeEach { println(it) } }
    thrown("getOrThrow") { ch.tryReceive().getOrThrow() }
    thrown("send") { ch.send("c") }
    thrown("trySend") { ch.trySend("c").getOrThrow() }
    val again = ch.iterator()
    thrown("hasNext") { again.hasNext() }
    thrown("next") { again.next() }
}

suspend fun withoutCause() {
    val ch = Channel<Int>(3)
    val none: Broken? = null
    println("${ch.close(none)} ${ch.close(Broken("late"))} ${ch.close(null)}")
    println(show(ch.receiveCatching()))
    println(show(ch.trySend(1)))
    thrown("receive") { ch.receive() }
    thrown("for") { for (n in ch) println(n) }
    thrown("send") { ch.send(1) }
    thrown("trySend") { ch.trySend(1).getOrThrow() }
}

// it is the very exception, for everybody
suspend fun identity() {
    val cause = Broken("same")
    val out: SendChannel<Unit> = Channel<Unit>().also { ch ->
        ch.close(cause)
        println(runCatching { ch.receive() }.exceptionOrNull() === cause)
        println(ch.receiveCatching().exceptionOrNull() === cause)
    }
    println(runCatching { out.send(Unit) }.exceptionOrNull() === cause)
}

suspend fun wakesReceivers() = coroutineScope {
    val ch = Channel<Int>()
    val waiting = List(3) { async { runCatching { ch.receive() }.exceptionOrNull()?.message } }
    delay(20)
    ch.close(cause = Broken("stop"))
    println(waiting.awaitAll())
}

fun finish(close: (Throwable?) -> Boolean): Boolean = close(Broken("by reference"))

suspend fun references() {
    val a = Channel<Int>()
    println(finish(a::close))
    println(a.tryReceive().exceptionOrNull()?.message)
    val b = Channel<Int>()
    val close = b::close
    println("${close(null)} ${close(null)}")
    val again: () -> Boolean = b::close
    println(again())
}

fun main() = runBlocking<Unit> {
    withCause()
    withoutCause()
    identity()
    wakesReceivers()
    references()
}
