// P-825: the text of a `ChannelResult`, and what `getOrThrow()` throws for one that has no exception
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.*

class Broken(message: String) : RuntimeException(message)
data class Job(val id: Int, val note: String?)

fun <T> texts(name: String, v: T) {
    val ch = Channel<T>(1)
    println("$name: ${ch.tryReceive()} ${ch.trySend(v)} ${ch.trySend(v)} ${ch.tryReceive()}")
}

fun thrown(name: String, f: () -> Any?) {
    try {
        println("$name: ${f()}")
    } catch (e: ClosedSendChannelException) {
        println("$name: ClosedSendChannelException ${e.message}")
    } catch (e: NoSuchElementException) {
        println("$name: NoSuchElementException ${e.message}")
    } catch (e: IllegalStateException) {
        println("$name: IllegalStateException ${e.message}")
    } catch (e: Broken) {
        println("$name: Broken ${e.message}")
    }
}

suspend fun closed() {
    val ch = Channel<Int>(1)
    ch.send(1)
    ch.close()
    println(ch.receiveCatching())
    println(ch.receiveCatching())
    println(ch.tryReceive())
    println(ch.tryReceive().toString() + "/" + ch.tryReceive().toString().length)
    println(listOf(ch.tryReceive(), Channel<Int>().tryReceive()))
    println(ch.tryReceive() to "pair")
    val any: Any? = ch.tryReceive()
    println("any $any")
    val none: ChannelResult<Int>? = null
    println("null $none")
    thrown("tryReceive") { ch.tryReceive().getOrThrow() }
    val result = ch.receiveCatching()
    thrown("receiveCatching") { result.getOrThrow() }
    thrown("trySend") { ch.trySend(1).getOrThrow() }
}

suspend fun closedWithCause() {
    val ch = Channel<Int>(1)
    ch.close(Broken("why"))
    println("${ch.receiveCatching()} ${ch.tryReceive()} ${ch.trySend(1)}")
    thrown("cause") { ch.tryReceive().getOrThrow() }
}

fun open() {
    val ch = Channel<Int>(1)
    thrown("empty") { ch.tryReceive().getOrThrow() }
    thrown("sent") { ch.trySend(1).getOrThrow() }
    thrown("full") { ch.trySend(2).getOrThrow() }
    thrown("received") { ch.tryReceive().getOrThrow() }
}

fun main() = runBlocking<Unit> {
    texts("Int", 5)
    texts("String", "s")
    texts("Char", 'c')
    texts("Double", 1.0)
    texts<Int?>("Int?", null)
    texts<String?>("String?", null)
    texts("List", listOf(1, 2))
    texts<List<Int>?>("List?", null)
    texts("data class", Job(1, null))
    texts("Unit", Unit)
    closed()
    closedWithCause()
    open()
}
