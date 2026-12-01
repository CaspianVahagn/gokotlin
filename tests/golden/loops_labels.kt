fun find(): Int {
    var found = -1
    outer@ for (i in 1..5) {
        for (j in 1..5) {
            if (i * j == 12) {
                found = i * 10 + j
                break@outer
            }
            if (j > i) continue@outer
        }
    }
    return found
}

fun grid() {
    outer@ for (i in 1..3) {
        for (j in 1..3) {
            if (j == 2) continue@outer
            if (i == 3) break@outer
            println(i * 10 + j)
        }
    }
}

fun whileLabel(): Int {
    var n = 0
    scan@ while (true) {
        n++
        var m = 0
        while (true) {
            m++
            if (m > 2) continue@scan
            if (n > 2) break@scan
        }
    }
    return n
}

// Kotlin labels are only unique per nesting, Go labels per function: the second one is renamed
fun twice() {
    a@ for (i in 0..2) {
        for (j in 0..2) {
            if (j == 1) continue@a
            println(i)
        }
    }
    a@ for (i in 5..6) {
        for (j in 0..2) {
            if (j == 1) break@a
            println(i)
        }
    }
}

// break inside a `when` that became a Go switch needs a label on the loop
fun inWhen() {
    for (i in 1..5) {
        when (i) {
            2 -> continue
            4 -> break
            else -> println(i)
        }
    }
}

// no label where Go's own break / continue already mean the right loop
fun plain() {
    for (i in 0..2) {
        for (j in 0..2) {
            if (j == 1) break
            println(i * 10 + j)
        }
    }
}

fun unusedLabel() {
    unused@ for (i in 0..1) println(i)
}

fun main() {
    println(find())
    grid()
    println(whileLabel())
    twice()
    inWhen()
    plain()
    unusedLabel()
}
