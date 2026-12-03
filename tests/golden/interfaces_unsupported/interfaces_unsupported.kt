fun interface Check {
    fun ok(x: Int): Boolean
    fun <T> tag(v: T): String = "check:" + v
}

fun main() {
    val even = Check { it % 2 == 0 }
    println(even.ok(2))
}
