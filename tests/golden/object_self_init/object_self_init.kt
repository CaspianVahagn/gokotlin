object Registry {
    fun size() = 3
    val total = Registry.size() * 2
}

object Fine {
    fun size() = 3
    val total = size() * 2
}

fun main() {
    println(Registry.total)
    println(Fine.total)
}
