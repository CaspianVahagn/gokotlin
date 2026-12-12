// P-256 (Q609): `fun main() = runBlocking { ... }` whose block ends in a value that is not Unit: Kotlin infers that type for `main` (here `Any`: the `try` is a `Job`,
// the `catch` is Unit); Go's `main` has no result, the value is evaluated and dropped
import kotlinx.coroutines.*

fun main() = runBlocking {
    try {
        coroutineScope {
            launch { error("worker failed") }
            launch { }
        }
    } catch (e: IllegalStateException) {
        println("caught: ${e.message}")
    }
}
