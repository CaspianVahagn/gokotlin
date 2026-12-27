// P-776: a window that the transform does not read is not copied; one that it reads or keeps is
class W(val v: Int)
fun main() {
    val xs = listOf(1, 2, 3)
    println(xs.chunked(2) { 5 })
    println(xs.windowed(2) { 5 })
    println(xs.windowed(2, 1, true) { _ -> "x" })
    println(xs.chunked(2) { it.sum() })
    var n = 0
    println(xs.chunked(2) { n++; n })
    println(xs.asIterable().chunked(2) { 5 })
    println(xs.asSequence().chunked(2) { 5 }.toList())
    println(setOf(1, 2).windowed(2) { 5 })
    println(intArrayOf(1, 2).map { 5 })
    println("abc".chunked(2) { 5 })
    val a = listOf(1)
    a.toList()
    val b = listOf(W(1))
    b.toList()
    println(xs.windowed(2) { it.toList() })
    println(xs.zip(xs) { _, _ -> 5 })
    println(xs.zipWithNext { _, _ -> 5 })
}
