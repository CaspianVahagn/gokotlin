// P-150: comparisons on constants that reach an inlined body through its parameters are decided at compile time;
// constant conditions the user wrote stay as written.
inline fun pick(flag: Boolean, a: Int, b: Int): Int {
    if (flag) return a
    return b
}

inline fun both(x: Boolean, y: Boolean): String = if (x && !y) "x only" else "other"

inline fun prefix(message: String?): String = if (message == null) "" else message + ". "

fun prefixed(m: String?): String = prefix(m) + prefix("msg")

inline fun countAfterFirst(xs: List<String>): Int {
    var n = 0
    for ((i, x) in xs.withIndex()) {
        if (i > 0) n += x.length
    }
    return n
}

fun main(args: Array<String>) {
    val xs = listOf(1, 2, 3, 4)
    println(xs.drop(1))
    println(xs.take(0))
    println(xs.take(-1))
    println(args.drop(1))
    println(pick(true, 1, 2))
    println(pick(false, 1, 2))
    println(both(true, false))
    println(both(false, true))

    // not constant: the branches stay
    val n = args.size
    println(xs.drop(n))
    println(xs.take(n))
    println(pick(n > 0, 3, 4))

    // the counter of a fused withIndex() loop is a `val` in the IR but changes: its comparison must stay
    println(xs.withIndex().filter { it.index > 0 }.map { it.value })

    println(countAfterFirst(listOf("a", "bb", "ccc")))

    // a constant message overload: no dead `messagePrefix(null)` arm
    println(prefixed("msg"))
    println(prefixed(null))

    // user-written constant condition: stays as written
    if (true) {
        println("written")
    }
}
