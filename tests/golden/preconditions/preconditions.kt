fun probe(tag: String): String {
    println("message built: " + tag)
    return tag
}

fun positive(x: Int): Int {
    require(x > 0) { "bad " + x }
    return x * 2
}

fun main() {
    println(positive(3))
    try {
        positive(-1)
    } catch (e: IllegalArgumentException) {
        println(e.message)
    }
    require(true) { probe("never built") }
    try {
        require(false) { probe("built on failure") }
    } catch (e: IllegalArgumentException) {
        println("caught " + e.message)
    }
    try {
        require(false)
    } catch (e: IllegalArgumentException) {
        println(e.message)
    }
    val present: String? = "here"
    val absent: String? = null
    println(requireNotNull(present))
    try {
        println(requireNotNull(absent))
    } catch (e: IllegalArgumentException) {
        println(e.message)
    }
    try {
        println(requireNotNull(absent) { "missing " + "name" })
    } catch (e: IllegalArgumentException) {
        println(e.message)
    }
    check(true) { probe("never built either") }
    try {
        check(false)
    } catch (e: IllegalStateException) {
        println(e.message)
    }
    try {
        check(false) { "state " + 7 }
    } catch (e: IllegalStateException) {
        println(e.message)
    }
    println(checkNotNull(present))
    try {
        println(checkNotNull(absent))
    } catch (e: IllegalStateException) {
        println(e.message)
    }
    try {
        error("boom " + 1)
    } catch (e: IllegalStateException) {
        println(e.message)
    }
    println("end")
}
