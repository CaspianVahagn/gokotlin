// P-871: `awaitAll(*xs)` and `joinAll(*xs)`
import kotlinx.coroutines.*
fun main() = runBlocking {
    val ds = arrayOf(async { 1 }, async { 2 })
    println(awaitAll(*ds)); println(awaitAll(async { 0 }, *ds))
    val js = List(2) { launch { delay(1) } }
    joinAll(*js.toTypedArray()); println("ok")
}
