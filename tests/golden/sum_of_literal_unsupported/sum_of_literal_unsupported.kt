// P-832: what Kotlin refuses too
fun main() {
    val xs = listOf(1, 2)
    val a: Long = xs.sumOf { 2 }
    val b: UInt = xs.sumOf { 2 }
    println(xs.sumOf { if (it > 1) 1.0 else 0 })
    println(xs.sumOf { it.toShort() })
}
