fun pick(flag: Boolean): String {
    val s: String = if (flag) "yes" else error("no")
    return s
}

fun never(): String {
    val s: String = error("boom")
    return s
}

fun later(): Int = TODO("later")

fun unfinished(): Int = TODO()

fun main() {
    println(pick(true))
    try {
        println(pick(false))
    } catch (e: IllegalStateException) {
        println(e.message)
    }
    val t: Int = if (false) TODO() else 3
    println(t)
    try {
        later()
    } catch (e: NotImplementedError) {
        println(e.message)
    }
    try {
        unfinished()
    } catch (e: NotImplementedError) {
        println(e.message)
    }
    println("end")
}
