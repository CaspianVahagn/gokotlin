// P-545: a Go result of a named function type (`context.CancelFunc`) among several results fits a Kotlin `() -> Unit`, also inside a `Pair`; `-duration`
import gokotlin.concurrent.*
import go.context.background
import go.context.Context
import go.time.Duration

class Job {
    private val context = background().withCancel()
    var other: Pair<Context, () -> Unit> = background().withCancel()
    fun stop() {
        val (_, cancel) = context
        cancel()
        other.second()
    }
}

fun make(): Pair<Context, () -> Unit> = background().withCancel()
fun take(p: Pair<Context, () -> Unit>) {
    p.second()
    println(p.first.err() != null)
}

fun main() {
    Job().stop()
    take(background().withCancel())
    take(background().withTimeout(1.seconds))
    take(make())
    val list = listOf(background().withCancel())
    list[0].second()
    val (c, cancel) = background().withCancel()
    take(c to cancel)
    var (_, again) = background().withCancel()
    again()
    again = { println("replaced") }
    again()

    println(-(2.seconds))
    val d: Duration = 3.seconds
    println(-d + d)
    println(-d)
}
