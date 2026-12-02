// select: receive, send, default and closed-channel cases; every case synchronises through channels (S5-06)
fun poll(ch: RecvChan<Int>): String {
    var text = ""
    select {
        onReceive(ch) { v -> text = "got $v" }
        default { text = "nothing ready" }
    }
    return text
}

fun trySend(ch: SendChan<Int>, v: Int): Boolean {
    var sent = false
    select {
        onSend(ch, v) { sent = true }
        default { }
    }
    return sent
}

fun main() {
    val buffered = Chan<Int>(1)
    println(poll(buffered))
    println(trySend(buffered, 1))
    println(trySend(buffered, 2)) // the buffer is full
    println(poll(buffered))

    // a blocking select: the producer goroutine is the only one that can make a case ready
    val data = Chan<Int>()
    val quit = Chan<Unit>()
    go {
        for (i in 1..3) data.send(i * 10)
        quit.close()
    }
    var total = 0
    var running = true
    while (running) {
        select {
            onReceive(data) { v -> total += v }
            onReceive(quit) { running = false }
        }
    }
    println("total $total")

    // a closed channel is always ready and yields the zero value; onReceiveOk tells it apart
    val closed = Chan<String>(1)
    closed.send("last")
    closed.close()
    for (round in 1..2) {
        select {
            onReceiveOk(closed) { v, ok -> println("round $round: [$v] $ok") }
        }
    }

    // the received value is a local of its case only
    val lengths = Chan<String>(1)
    lengths.send("hello")
    select {
        onReceive(lengths) { s ->
            val n = s.length
            println("length $n")
        }
    }
}
