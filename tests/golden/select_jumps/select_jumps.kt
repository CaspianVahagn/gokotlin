// select cases are inline: `break`, `continue` and `return` work inside them; Go's `break` would only leave the select, so a loop gets a label (P-31)
fun filled(vararg values: Int): Chan<Int> {
    val ch = Chan<Int>(values.size)
    for (v in values) ch.send(v)
    return ch
}

// break out of `while (true)`: the loop is labelled, the select is not
fun sumUntilClosed(ch: Chan<Int>): Int {
    var total = 0
    while (true) {
        select {
            onReceiveOk(ch) { v, ok ->
                if (!ok) break
                total += v
            }
        }
    }
    return total
}

// continue needs no label: Go's `continue` ignores the select
fun skipOdd(ch: Chan<Int>): Int {
    var total = 0
    for (i in 1..4) {
        select {
            onReceive(ch) { v ->
                if (v % 2 != 0) continue
                total += v
            }
            default { total += 100 }
        }
    }
    return total
}

// a return from the function
fun firstNegative(ch: RecvChan<Int>): Int {
    while (true) {
        select {
            onReceive(ch) { v -> if (v < 0) return v }
            default { return 0 }
        }
    }
}

// a labelled break of the outer loop, the inner loop stays plain
fun findBig(rows: List<Chan<Int>>): Int {
    var found = -1
    outer@ for (row in rows) {
        for (i in 1..2) {
            select {
                onReceive(row) { v ->
                    if (v > 50) {
                        found = v
                        break@outer
                    }
                }
                default { }
            }
        }
    }
    return found
}

// return@onReceive ends the case only: the select is labelled
fun describe(ch: RecvChan<Int>): String {
    var text = "none"
    select {
        onReceive(ch) { v ->
            if (v == 0) return@onReceive
            text = "got $v"
        }
        default { text = "empty" }
    }
    return text
}

// jumps inside a try in a case
fun guarded(ch: Chan<Int>): Int {
    var total = 0
    while (true) {
        select {
            onReceiveOk(ch) { v, ok ->
                try {
                    if (!ok) break
                    if (v == 7) return@onReceiveOk
                    if (v == 9) throw IllegalStateException("nine")
                    total += v
                } catch (e: IllegalStateException) {
                    total += 1000
                }
            }
        }
    }
    return total
}

// a select in a loop without any jump out of a case: no label
fun countTo(ch: Chan<Int>, n: Int): Int {
    var seen = 0
    while (seen < n) {
        select {
            onReceive(ch) { seen++ }
        }
    }
    return seen
}

fun closed(vararg values: Int): Chan<Int> {
    val ch = filled(*values)
    ch.close()
    return ch
}

fun main() {
    println(sumUntilClosed(closed(1, 2, 3)))
    println(skipOdd(filled(1, 2, 3)))
    println(firstNegative(filled(4, 5, -6, 7)))
    println(firstNegative(filled(4)))
    println(findBig(listOf(filled(1, 2), filled(60, 3), filled(70))))
    println(findBig(listOf(filled(1))))
    println(describe(filled(0)))
    println(describe(filled(5)))
    println(describe(Chan<Int>()))
    println(guarded(closed(1, 7, 2, 9, 3)))
    println(countTo(filled(1, 2, 3), 3))
}
