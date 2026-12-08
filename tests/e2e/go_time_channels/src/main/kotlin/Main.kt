import go.time.*
import gokotlin.concurrent.*

fun main() {
    // time.After: a <-chan time.Time, the struct by value, read by a select case and by receive()
    val never = Chan<String>()
    var result = ""
    select {
        onReceive(never) { v -> result = v }
        onReceive(after(20.milliseconds)) { t -> result = "after " + (t.year() > 2000) }
    }
    println(result)

    val t2 = after(5.milliseconds).receive()
    println("receive " + (t2.unix() > 0))

    // a Ticker.C is the same channel type; the tk.stops with defer
    val tk = ticker(5.milliseconds)
    defer { tk.stop() }
    var ticks = 0
    while (ticks < 3) {
        select {
            onReceive(tk.c) { t -> if (t.unixNano() > 0) ticks++ }
            onAfter(2.seconds) { error("the ticker did not tick") }
        }
    }
    println("ticks $ticks")

    // P-140: a `for` over the channel of the ticker converts every element (`t` is a Time, not a pointer to one)
    var looped = 0
    for (t in tk.c) {
        if (t.unixNano() > 0) looped++
        if (looped == 2) break
    }
    println("looped $looped")

    val (v, ok) = after(1.milliseconds).receiveOk()
    println("receiveOk " + (v.unix() > 0) + " " + ok)
}
