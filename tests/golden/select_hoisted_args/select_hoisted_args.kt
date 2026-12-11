import gokotlin.concurrent.*

// P-232 (GK-088): an argument of a select case that needs statements (an `if`, a `when`, an elvis) is evaluated before the Go `select`, which
// evaluates the channels and values of its cases once, in source order, when it is reached; an earlier argument that is not a plain read is
// kept in a temporary first, so the order stays Kotlin's

fun <T> pick(name: String, v: T): T { println("  eval $name"); return v }

// the GK-088 shape: an `if` in the duration of onAfter
fun gk088(c: Chan<Int>, left: Long): String {
    var r = ""
    select {
        onReceive(c) { _ -> r = "received" }
        onAfter((if (left < 1L) 1L else left).milliseconds) { r = "timeout" }
    }
    return r
}

// `if` / `when` / elvis as the channel of onReceive and onSend and as the sent value; only the first case is ready
fun order(ready: Chan<Int>, out: Chan<String>, primary: Boolean, fallback: Chan<Int>?, never: Chan<Int>, label: String?) {
    val name = label ?: "none"
    select {
        onReceive(pick("first", ready)) { v -> println("$name received $v") }
        onSend(if (primary) pick("second", out) else out, when { primary -> pick("value p", "p"); else -> pick("value q", "q") }) { println("$name sent") }
        onReceive(fallback ?: pick("third", never)) { v -> println("$name fallback $v") }
    }
}

// a `when` with a subject as the duration, then a send of a nullable value from an `if`
fun timed(mode: String, slots: Chan<Int?>, n: Int): String {
    var r = ""
    select {
        onSend(slots, if (n > 0) n else null) { r = "sent ${if (n > 0) n else 0}" }
        onAfter(when (mode) { "fast" -> 20; else -> 30 }.milliseconds) { r = "timeout $mode" }
    }
    return r
}

// a later argument assigns the variable that an earlier one reads: the earlier read is kept in a temporary before the assignment runs
fun reassigned(ready: Chan<Int>, never: Chan<Int>): String {
    var ch = ready
    var r = ""
    select {
        onReceive(ch) { v -> r = "first $v" }
        onReceive(run { ch = never; ch }) { v -> r = "second $v" }
    }
    return r
}

// a jump in an argument: `return` and `break` leave before the select is reached
fun firstOf(inputs: List<Chan<Int>?>): String {
    var got = "none"
    for (c in inputs) {
        select {
            onReceive(c ?: break) { v -> got = "got $v" }
            default { }
        }
    }
    return got
}

fun orReturn(c: Chan<Int>?): String {
    var r = "?"
    select {
        onReceive(c ?: return "no channel") { v -> r = "got $v" }
    }
    return r
}

fun main() {
    println(gk088(Chan<Int>(), 0L))
    val one = Chan<Int>(1)
    one.send(7)
    println(gk088(one, 60_000L))

    val ready = Chan<Int>(1)
    ready.send(1)
    order(ready, Chan<String>(), true, null, Chan<Int>(), "x")
    ready.send(2)
    order(ready, Chan<String>(), false, Chan<Int>(), Chan<Int>(), null)

    val slots = Chan<Int?>(1)
    println(timed("fast", slots, 3))
    println(slots.receive())
    println(timed("fast", slots, 0))
    println(timed("slow", slots, 5))
    println(slots.receive())

    val full = Chan<Int>(1)
    full.send(4)
    println(firstOf(listOf(Chan<Int>(), null, full)))
    println(firstOf(listOf(Chan<Int>(), full)))
    println(orReturn(null))
    full.send(5)
    println(orReturn(full))
    full.send(6)
    println(reassigned(full, Chan<Int>()))
}
