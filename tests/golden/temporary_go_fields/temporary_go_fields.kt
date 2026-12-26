// P-543: Go fields, channels and goroutines between two operands, and a Go callback that takes a struct by value.
import go.log.slog.Attr
import go.log.slog.LevelInfo
import go.log.slog.int
import go.log.slog.newRecord
import go.log.slog.string
import go.net.url.URL
import go.net.url.parse
import go.time.now
import gokotlin.concurrent.*

class Box(val ch: Chan<Int>) {
    var seen = 0
    fun take(): Int { seen += 1; return ch.receive() }
}

fun rewrite(u: URL): String { u.host = "changed"; return "+" }
fun peek(u: URL): String = u.host

fun goField(u: URL) = u.host + rewrite(u) + u.host
fun goFieldRead(u: URL) = u.host + peek(u) + u.host
fun channel(b: Box) = b.seen + b.take() + b.seen
fun started(b: Box): Int {
    val before = b.seen
    val done = Chan<Int>(0)
    go { b.seen = 50; done.close() }
    done.receive()
    return before + b.seen
}
fun waiting(b: Box, done: Chan<Int>) = b.seen * 1000 + done.receive() + b.seen

fun keep(a: Attr, out: MutableList<Attr>) { out.add(a) }

fun main() {
    println(goField(parse("http://first/x")))
    println(goFieldRead(parse("http://first/x")))
    val b = Box(Chan(2)); b.ch.send(5); b.ch.send(6)
    println(channel(b)); println(started(b))
    val done = Chan<Int>(0)
    go { b.seen = 7; done.close() }
    done.receive()
    println(waiting(b, done))

    val r = newRecord(now(), LevelInfo, "hello", 0uL)
    r.addAttrs(int("n", 1), string("s", "two"))
    r.attrs { a -> println(a.key); true }
    val kept = mutableListOf<Attr>()
    r.attrs { a -> keep(a, kept); true }
    r.attrs { _ -> false }
    println(kept.map { it.key + "=" + it.value })
}
