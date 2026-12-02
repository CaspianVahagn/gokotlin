val top: Int by lazy {
    println("init top")
    40 + 2
}

val other: String by lazy {
    println("init other")
    "other"
}

val quiet: Int by lazy(LazyThreadSafetyMode.NONE) {
    println("init quiet")
    7
}

val published: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
    println("init published")
    "pub"
}

fun main() {
    println("start")
    println(top)
    println(top)
    println(other)
    println(other + "!")
    println(quiet)
    println(quiet)
    println(published)
    println(LazyThreadSafetyMode.PUBLICATION)
}
