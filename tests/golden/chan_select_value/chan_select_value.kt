// P-541: `select` with a value, `trySend` / `tryReceive`
import gokotlin.concurrent.*
import go.context.background

fun offer(ch: Chan<Int>, v: Int): Boolean {
    select {
        onSend(ch, v) { return true }
        default { return false }
    }
}

fun next(ch: Chan<Int>): Int = select {
    onReceive(ch) { it }
    default { -1 }
}

fun said(s: String): String { println(s); return s }

fun pick(a: Chan<Int>, b: Chan<String>): String = select {
    onReceive(a) { v -> "int $v" }
    onReceive(b) { s -> "string $s" }
}

fun asReturn(ch: Chan<Int>): String {
    return select {
        onReceiveOk(ch) { v, ok ->
            if (!ok) return@onReceiveOk "closed"
            val twice = v * 2
            "got $twice"
        }
        default { "empty" }
    }
}

fun throwing(ch: Chan<Int>): Int = select {
    onReceive(ch) { error("received $it") }
    default { 7 }
}

fun loop(ch: Chan<Int>): Int {
    var sum = 0
    while (true) {
        val v = select {
            onReceiveOk(ch) { v, ok ->
                if (!ok) break
                if (v % 2 == 1) continue
                v
            }
        }
        sum += v
    }
    return sum
}

fun nested(a: Chan<Int>, b: Chan<Int>): Int = select {
    onReceive(a) { x ->
        x + select<Int> {
            onReceive(b) { it * 10 }
            default { 0 }
        }
    }
    default { -5 }
}

fun show(n: Int, s: String) = println("$n $s")

fun apply(f: () -> String): String = f()

fun chanOf(vararg xs: Int): Chan<Int> {
    val c = Chan<Int>(10)
    for (x in xs) c.send(x)
    return c
}

fun main() {
    val ch = Chan<Int>(1)
    println(offer(ch, 1))
    println(offer(ch, 2))
    println(next(ch))
    println(next(ch))

    val words = Chan<String>(1)
    words.send("w")
    println(pick(ch, words))
    println(asReturn(ch))
    ch.send(4)
    println(asReturn(ch))
    println(throwing(ch))
    ch.send(3)
    try { throwing(ch) } catch (e: IllegalStateException) { println(e.message) }

    val closed = chanOf(1, 2, 3, 4)
    closed.close()
    println(loop(closed))
    println(nested(chanOf(1), chanOf(2)))
    println(nested(chanOf(1), Chan<Int>()))
    println(nested(Chan<Int>(), Chan<Int>()))

    // Go evaluates the channels and the sent values of all cases first
    val out = Chan<String>(1)
    var last = "none"
    last = select {
        onSend(out, said("value")) { "sent" }
        onReceive(Chan<Int>()) { "never $it" }
    }
    println(last)
    show(said("arg").length, select { onReceive(out) { it } })
    println(apply { select { default { "lambda" } } })
    val unused = chanOf(9)
    select {
        onReceive(unused) { it }
        default { 0 }
    }
    var count = 0
    select {
        onSend(unused, 1) { count++ }
        default { println("full") }
    }
    println(count)

    println(ch.trySend(5))
    println(ch.trySend(6))
    println(ch.tryReceive())
    println(ch.tryReceive())
    ch.close()
    println(ch.tryReceive())
    val opt = Chan<String?>(2)
    opt.send(null)
    opt.send("x")
    println(opt.tryReceive())
    println(opt.tryReceive())
    val ctx = background()
    println(select<String> {
        onDone(ctx) { "done" }
        onAfter(1.5.milliseconds) { "timeout" }
    })
    println(1.2.seconds)
    println(1.5.nanoseconds.nanoseconds())
    println(0.5.minutes)
    println(1.5.hours)
    println(0.5.days)
    println(2.5.microseconds)
    try { println((0.0 / 0.0).seconds) } catch (e: IllegalArgumentException) { println(e.message) }
    println((1.0 / 0.0).seconds.nanoseconds())
    leaving()
}

// a valued `select` whose every case returns or throws declares nothing
fun show(x: Int) = println(x)
fun early(): String {
    show(select<Int> { default { return "returned" } })
    return "not here"
}
fun thrown(what: String): Nothing = throw IllegalStateException(what)
fun leaving() {
    val tr = try { select<Int> { default { thrown("b") } } } catch (x: IllegalStateException) { 13 }
    println(tr)
    println(early())
    try { val x: Int = select { default { thrown("never read") } } } catch (e: IllegalStateException) { println(e.message) }
    try { val x: Int = select { default { throw IllegalStateException("read") } }; println(x) } catch (e: IllegalStateException) { println(e.message) }
    try { var x = 0; println(x); x = select { default { throw IllegalStateException("assigned") } }; println(x) } catch (e: IllegalStateException) { println(e.message) }
    try { println("${select<Int> { default { thrown("template") } }}") } catch (e: IllegalStateException) { println(e.message) }
}
