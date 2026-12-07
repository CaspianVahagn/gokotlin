import go.time.*
import gokotlin.concurrent.*

fun main() {
    val t = unix(1796640085L, 0L).utc()
    // a chain of value-receiver methods keeps the Go value; only its end is boxed
    val rounded = t.add(90.seconds).truncate(1.hours).utc()
    println(rounded.format("15:04:05"))
    // the receiver of the chain is a copy: t is unchanged
    println(t.format("15:04:05"))
    val later = t.add(1.hours)
    println(later.sub(t).hours())
    println(t.format("15:04:05"))
}
