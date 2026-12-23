import go.flag.ContinueOnError
import go.flag.newFlagSet
import go.time.Duration
import go.time.Millisecond
import go.time.Second
import go.time.times
import gokotlin.concurrent.seconds

// P-442 (MQ-010): a Go `*time.Duration` is a `Duration?`, the same pointer, as `*int` is an `Int?`: `parse` writes through the pointer that `duration` returned
class Options(var wait: Duration) {
    var retry: Duration? = null
}

fun show(d: Duration?): String = if (d == null) "none" else "${d.toLong() / 1000000L}ms"

fun main() {
    val fs = newFlagSet("x", ContinueOnError)
    val every = fs.duration("every", 1.seconds, "interval")
    println(show(every))
    val o = Options(2 * Second)
    fs.durationVar(o.wait, "wait", o.wait, "how long to wait")
    var limit = 5 * Second
    fs.durationVar(limit, "limit", limit, "limit")
    fs.parse(listOf("-every", "250ms", "-wait", "3s"))
    println(show(every))
    println(every!! + Millisecond > Second)
    println("${show(o.wait)} ${show(limit)} ${show(o.retry)}")
    o.retry = every
    println(show(o.retry))
}
