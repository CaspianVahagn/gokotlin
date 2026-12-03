// a Go channel carries no direction at run time: `is` / `as` to a channel type is not supported (ADR-0029 section 6, Q154)
import kotlinx.coroutines.channels.*

fun direction(x: Any, ch: Channel<Int>) {
    println(x is ReceiveChannel<*>)
    val s = x as SendChannel<Int>
    s.trySend(1)
    println(ch is SendChannel<Int>)
}

fun main() {
    direction(1, Channel(1))
}
