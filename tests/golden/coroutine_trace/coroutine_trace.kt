// the trace of an exception that a child coroutine throws and nobody catches (ADR-0029 section 10, P-35): it is the child's, with its Kotlin frames and
// their .kt lines; the frames of the rt scope machinery and of the Go runtime are not in it.
import kotlinx.coroutines.*

class WorkFailed(message: String) : Exception(message)

suspend fun step(n: Int) {
    delay(1)
    if (n == 3) throw WorkFailed("step $n failed")
}

suspend fun worker(n: Int) {
    step(n)
}

fun main() = runBlocking {
    println("start")
    coroutineScope {
        launch { worker(1) }
        launch { worker(3) }
    }
    println("not reached")
}
