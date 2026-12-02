fun interface Check {
    fun ok(x: Int): Boolean
    fun not(x: Int): Boolean = !ok(x)
}

fun main() {
    val even = Check { it % 2 == 0 }
    println(even.ok(2))
}
