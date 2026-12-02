// channels: make, send, receive, close, range, receive with ok, direction narrowing (S5-06)
fun produce(out: SendChan<Int>, n: Int) {
    for (i in 1..n) out.send(i * i)
    out.close()
}

fun sum(input: RecvChan<Int>): Int {
    var total = 0
    for (x in input) total += x
    return total
}

fun main() {
    // buffered: no receiver needed for the first sends
    val buffered = Chan<String>(2)
    buffered.send("a")
    buffered.send("b")
    buffered.close()
    println(buffered.receive())
    val (v, ok) = buffered.receiveOk()
    println("$v $ok")
    val (z, open) = buffered.receiveOk()
    println("[$z] $open")
    println("[${buffered.receive()}]")

    // unbuffered: a producer goroutine, the range ends when it closes the channel
    val squares = Chan<Int>()
    go { produce(squares, 5) }
    println(sum(squares))

    // a done channel carries no data
    val done = Chan<Unit>()
    val results = Chan<Int>(3)
    go {
        for (i in 0..2) results.send(i + 10)
        results.close()
        done.close()
    }
    done.receive()
    for (r in results) println(r)
}
