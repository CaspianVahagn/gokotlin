// P-191: a counting loop whose body ends in `return`, `throw`, `break` or `continue` keeps its step as the post statement of the Go `for`
// (`continue` runs it): the step after the body's last statement is unreachable in Kotlin, not in Go.
fun firstGo(lines: List<String>): Int {
    for (i in lines.indices) {
        if (!lines[i].startsWith("go ")) continue
        return i
    }
    return -1
}

fun firstEven(n: Int): Int {
    for (i in 0 until n) {
        if (i % 2 == 1 || i == 0) continue
        return i
    }
    return -1
}

fun firstFrom(a: Int, b: Int, xs: List<Int>): Int {
    for (i in a..b) {
        if (xs[i] < 10) continue
        return xs[i]
    }
    return 0
}

fun lastDown(xs: List<String>): String {
    for (i in xs.size - 1 downTo 0 step 2) {
        if (xs[i].isEmpty()) continue
        return xs[i]
    }
    return "none"
}

fun check(xs: List<Int>): Int {
    for (i in xs.indices) {
        if (xs[i] >= 0) continue
        throw IllegalStateException("negative at $i")
    }
    return xs.size
}

fun countUntilBreak(xs: List<String>): Int {
    var n = 0
    for (i in xs.indices) {
        n += xs[i].length
        if (n < 3) continue
        break
    }
    return n
}

fun skipAll(xs: List<String>): Int {
    var seen = 0
    for (i in 1..xs.size) {
        seen += i
        if (xs[i - 1].length > 1) println(xs[i - 1].uppercase())
        continue
    }
    return seen
}

fun nested(rows: List<List<Int>>): Int {
    outer@ for (r in rows.indices) {
        for (c in rows[r].indices) {
            if (rows[r][c] == 0) continue@outer
            if (rows[r][c] < 0) break@outer
            return r * 10 + c
        }
    }
    return -1
}

// a loop up to the limit of its type is guarded (Q44): its next test stays in the header too
fun nearMax(): Long {
    for (i in Long.MAX_VALUE - 2..Long.MAX_VALUE) {
        if (i.toString().endsWith("5")) continue
        return i
    }
    return 0L
}

fun main() {
    println(firstGo(listOf("a", "go 1.26")))
    println(firstGo(listOf("module x", "require y")))
    println(firstEven(7))
    println(firstFrom(1, 3, listOf(50, 1, 2, 30, 40)))
    println(firstFrom(0, 1, listOf(1, 2)))
    println(lastDown(listOf("a", "b", "", "d", "")))
    println(lastDown(listOf("", "x", "")))
    println(check(listOf(1, 2)))
    try {
        check(listOf(1, -2))
    } catch (e: IllegalStateException) {
        println(e.message)
    }
    println(countUntilBreak(listOf("a", "bc", "def")))
    println(skipAll(listOf("x", "yy", "z")))
    println(nested(listOf(listOf(0, 5), listOf(7, 8))))
    println(nested(listOf(listOf(-1), listOf(7))))
    println(nearMax())
}
