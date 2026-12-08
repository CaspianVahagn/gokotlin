// P-138 (Q442): the receiver of a lambda with receiver that an inline function runs is named after its type (`sb`, `list`, `out`), not `_this_buildString`.
class Counter {
    var n = 0
    fun bump() { n++ }
}

inline fun counting(block: Counter.() -> Unit): Int {
    val c = Counter()
    c.block()
    return c.n
}

fun main() {
    val text = buildString {
        append("a")
        append("b")
    }
    val list = buildList {
        add(1)
        add(2)
    }
    val bumps = counting {
        bump()
        bump()
        counting { bump() }
    }
    println(text + " " + list + " " + bumps)
}
