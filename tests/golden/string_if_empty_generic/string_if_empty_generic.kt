// P-79: ifEmpty / ifBlank are typed like Kotlin, R is a supertype of the receiver
fun main() {
    val e: String? = "".ifEmpty { null }
    println(e == null)
    val a: String? = "a".ifEmpty { null }
    println(a)
    println(" ".ifBlank { "x" })
    println("".ifBlank { "y" })
    println("  z".ifBlank { "w" })
    println(emptyList<Int>().ifEmpty { listOf(1) })
    println(listOf(2).ifEmpty { listOf(1) })
}
