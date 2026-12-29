// P-832: the overload by the result of the lambda, where that is a literal: `Int` as in Kotlin. `st` names the static type
fun st(x: Int): String = "Int $x"
fun st(x: Long): String = "Long $x"
fun st(x: Double): String = "Double $x"
fun st(x: UInt): String = "UInt $x"
fun st(x: ULong): String = "ULong $x"

val long = 5L
val none: Int? = null

fun main() {
    val xs = listOf(1, 2)
    println(st(xs.sumOf { 2 }))
    println(st(xs.sumOf { -2L }))
    println(st(xs.sumOf { if (it > 1) 1 else 0 }))
    println(st(xs.sumOf { when { it > 1 -> 5; else -> 6 } }))
    println(st(xs.sumOf { val y = it; if (y > 1) return@sumOf 3; 4 }))
    println(st(xs.sumOf { try { 1 } catch (e: Exception) { 2 } }))
    println(st(xs.sumOf { run { 2 } }))
    println(st(xs.sumOf { it.let { 2 } }))
    println(st(xs.sumOf { none ?: 2 }))
    println(st(xs.sumOf { 1 + 2 * 3 }))
    println(st(xs.sumOf { listOf(1).sumOf { 2 } }))
    println(st(xs.sumOf { 3000000000 }))
    println(st(xs.sumOf { if (it > 1) 1L else 0 }))
    println(st(xs.sumOf { if (it > 1) 1 else long }))
    println(st(xs.sumOf { it * 2L }))
    println(st(xs.sumOf { 2.5 }))
    println(st(xs.sumOf { if (it > 1) 1.0 else 0.0 }))
    println(st(xs.sumOf { 2u }))
    println(st(xs.sumOf { if (it > 1) 1u else 0u }))
    println(st(xs.sumOf { 2uL }))
    println(st(xs.sumOf { it }))
    println(st(xs.toSet().sumOf { 2 }))
    println(st(arrayOf(1, 2).sumOf { 2 }))
    println(st(intArrayOf(1, 2).sumOf { 2u }))
    println(st(sequenceOf(1, 2).sumOf { 2 }))
    println(st((1..3).sumOf { 2 }))
    println(st("ab".sumOf { 2 }))
    println(st(mapOf(1 to 2).values.sumOf { 1 }))
    println(st(xs.sumOf { 1 } + xs.sumOf { 2L }))
    println(xs.sumOf { 2 } % 3)
    println(st(xs.maxOf { 2 }))
    println(st(xs.minOf { if (it > 1) 1 else 0 }))
    println(st(xs.maxOf { if (it > 1) 1.5 else 0.5 }))
    println(st(xs.maxOfOrNull { 2L }!!))
    println(xs.sortedBy { if (it > 1) 1 else 2 })
    println(xs.maxBy { 2 })
}
