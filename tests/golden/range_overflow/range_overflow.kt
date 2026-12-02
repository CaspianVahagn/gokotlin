// Q44: a counting loop whose end is within one step of the type's limit terminates (guarded form); other loops stay plain.
fun main() {
    // end = Long.MAX_VALUE, step 1
    var count = 0
    for (i in Long.MAX_VALUE - 2..Long.MAX_VALUE) {
        count++
        println(i)
    }
    println(count)

    // step that jumps over the limit
    for (i in Long.MAX_VALUE - 5..Long.MAX_VALUE step 4) println(i)

    // downTo Long.MIN_VALUE, `continue` still steps
    for (i in Long.MIN_VALUE + 2 downTo Long.MIN_VALUE) {
        if (i == Long.MIN_VALUE + 1) continue
        println(i)
    }

    // an empty range with a guarded end
    for (i in Long.MAX_VALUE..Long.MAX_VALUE - 1) println("never")

    // `until` with a step that overflows
    for (i in Long.MAX_VALUE - 6 until Long.MAX_VALUE step 3) println(i)

    // plain loops stay plain
    var sum = 0L
    for (i in 1L..10L) sum += i
    println(sum)
    val limit = 5
    for (i in 0..limit step 2) println(i)
}
