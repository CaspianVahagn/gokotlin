// P-83: isEmpty / isNotEmpty on Array<T> and the primitive arrays.
fun main() {
    val ints = IntArray(0)
    val bytes = ByteArray(3)
    val names = arrayOf("a", "b")
    println(ints.isEmpty())
    println(ints.isNotEmpty())
    println(bytes.isEmpty())
    println(bytes.isNotEmpty())
    println(names.isEmpty())
    println(names.isNotEmpty())
}
