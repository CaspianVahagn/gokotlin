// P-651: safe calls on a nullable `Channel` of kotlinx.coroutines. The output is that of JVM Kotlin.

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.*

fun send(c: SendChannel<Int>) { println(c.trySend(1).isSuccess) }
fun recv(c: ReceiveChannel<Int>) { println(c.tryReceive().getOrNull()) }

suspend fun all(c: Channel<Int>?) {
    c?.send(2)
    println(c?.receive())
    println(c?.trySend(3)?.isSuccess)
    println(c?.tryReceive()?.getOrNull())
    c?.trySend(4)
    c?.tryReceive()
    if (c != null) { send(c); recv(c) }
    c?.let { send(it); recv(it) }
    val s: SendChannel<Int>? = c
    s?.trySend(5)
    val r: ReceiveChannel<Int>? = c
    println(r?.tryReceive()?.getOrNull())
    c?.close()
}

fun main() = runBlocking {
    all(Channel(10))
    all(null)
}
