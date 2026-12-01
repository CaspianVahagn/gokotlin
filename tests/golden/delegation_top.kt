val top: Int by lazy {
    println("init top")
    40 + 2
}

val other: String by lazy {
    println("init other")
    "other"
}

fun main() {
    println("start")
    println(top)
    println(top)
    println(other)
    println(other + "!")
}
