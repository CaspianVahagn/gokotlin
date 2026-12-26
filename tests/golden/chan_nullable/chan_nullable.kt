// P-651: the channel functions on a nullable channel, also `SendChan` / `RecvChan`.

class H(val c: Chan<Int>?)

var effects = 0
fun next(): Int { effects++; return effects }

fun all(c: Chan<Int>?) {
    c?.send(next())
    println(c?.receive())
    c?.trySend(next())
    println(c?.tryReceive())
    println(c?.trySend(next()))
    println(c?.receiveOk())
    c?.trySend(next())
    c?.tryReceive()
    val sent = c?.trySend(1) ?: false
    println(sent)
    println(c?.tryReceive() ?: -1)
}

fun sender(c: SendChan<Int>?) {
    c?.send(7)
    println(c?.trySend(8))
    c?.trySend(9)
    c?.close()
}

fun reader(c: RecvChan<Int>?) {
    println(c?.tryReceive())
    println(c?.receive())
    println(c?.receiveOk())
    c?.tryReceive()
    if (c != null) for (x in c) println(x)
}

fun <T> generic(c: Chan<T>?, v: T) {
    println(c?.trySend(v))
    println(c?.tryReceive())
}

fun narrowed(c: Chan<Int>?) {
    if (c != null) {
        c.trySend(5)
        println(c.tryReceive())
        sender2(c)
        reader2(c)
    }
    c?.let { it.trySend(6); println(it.tryReceive()) }
    val s: SendChan<Int>? = c
    s?.trySend(11)
    val r: RecvChan<Int>? = c
    println(r?.tryReceive())
}

fun sender2(c: SendChan<Int>) { c.trySend(3) }
fun reader2(c: RecvChan<Int>) { println(c.tryReceive()) }

fun main() {
    val c = Chan<Int>(10)
    all(c)
    all(null)
    sender(null)
    reader(null)
    val d = Chan<Int>(10)
    sender(d)
    reader(d)
    generic(Chan<String>(1), "a")
    generic<String>(null, "a")
    narrowed(c)
    narrowed(null)
    val h: H? = H(c)
    h?.c?.trySend(12)
    println(h?.c?.tryReceive())
    println(effects)
}
