import kotlinx.coroutines.*

// the code under test: concurrent work that the test waits for
suspend fun sumAsync(values: List<Int>): Int = coroutineScope {
    val parts = values.map { v -> async { v * 2 } }
    var total = 0
    for (p in parts) total += p.await()
    total
}

fun main() = runBlocking {
    println(sumAsync(listOf(1, 2, 3)))
}
