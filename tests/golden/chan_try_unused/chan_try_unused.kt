// P-647: `trySend` / `tryReceive` whose result nothing uses are a `select` with an empty `default` and no variable.

class H(val n: Int)

var effects = 0
fun next(): Int {
    effects++
    return effects
}

fun <T> push(ch: Chan<T>, v: T) {
    ch.trySend(v)
    ch.tryReceive()
    ch.trySend(v)
}

fun run(f: () -> Unit) = f()

class W(val ch: Chan<Int>) {
    inline fun offer(v: Int) = ch.trySend(v)
    inline fun poll() = ch.tryReceive()
}

fun statements(c: Chan<Int>, flag: Boolean) {
    W(c).offer(next())
    W(c).poll()
    if (flag) c.trySend(1)
    if (flag) c.tryReceive() else c.trySend(2)
    when {
        flag -> c.trySend(1)
        else -> c.tryReceive()
    }
    try {
        c.trySend(1)
    } finally {
        c.tryReceive()
    }
    !c.trySend(1)
    c.tryReceive() ?: next()
    c.tryReceive()?.let { println(it) }
    c.trySend(1).also { println("sent $it") }
    run { c.trySend(3) }
    with(c) {
        trySend(4)
        tryReceive()
    }
    c.run { tryReceive() }
    listOf(1, 2).forEach { c.trySend(it) }
    listOf(1, 2).forEach { c.tryReceive() }
    val unused = c.trySend(9)
    c.receiveOk()
}

fun main() {
    val c = Chan<Int>(1)
    c.trySend(1)
    c.tryReceive()
    for (i in 0..<3) c.trySend(next())
    for (i in 0..<3) c.tryReceive()
    run { c.trySend(next()) }
    run { c.tryReceive() }
    val h = Chan<H>(2)
    h.trySend(H(next()))
    h.tryReceive()
    h.tryReceive()
    push(Chan<String>(1), "a")
    val d = Chan<Int>(10)
    statements(d, true)
    statements(d, false)
    println("${d.tryReceive()} ${d.tryReceive()} ${d.trySend(5)} $effects")
}
