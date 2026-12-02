inline fun each3(f: (Int) -> Unit) {
    f(1)
    f(2)
    f(3)
}

inline fun <T> pick(flag: Boolean, f: () -> T, g: () -> T): T = if (flag) f() else g()

fun firstOver(limit: Int): Int {
    each3 {
        if (it > limit) return it
    }
    return -1
}

fun labeled(limit: Int): String {
    var seen = 0
    each3 outer@{
        if (it > limit) return@outer
        seen += it
    }
    return "seen=$seen"
}

fun chosen(flag: Boolean): Int {
    val v = pick(flag, { 10 }, { 20 })
    return v + 1
}

fun main() {
    println(firstOver(1))
    println(firstOver(5))
    println(labeled(2))
    println(chosen(true))
    println(chosen(false))
}
