// P-648: `awaitAll()` of jobs without a value and a `map` with a suspend call are lists of `Unit`.
import kotlinx.coroutines.*
fun main() = runBlocking {
    val rs = listOf(1, 2).map { n -> async { delay(n * 40L); println("w$n") } }.awaitAll()
    println(rs)
    listOf(1, 2).map { n -> launch { delay(n * 40L); println("l$n") } }.joinAll()
    println(listOf(1, 2).map { delay(1); println("d$it") })
    coroutineScope { listOf(1).map { async { println("x") } }.awaitAll() }
    val t: List<Unit> = coroutineScope { listOf(1).map { async { println("y") } }.map { it.await() } }
    println(t)
}
