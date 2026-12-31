// P-862: a range that a lambda gives in a branch, from a `val` or to a function that stays a call is still no Go value: one message for each
fun main() {
    val xs = listOf(1, 2)
    val r = 1..2
    println(xs.flatMap { r })
    println(xs.flatMap { if (it > 1) 1..it else listOf(7) })
    println(xs.flatMap { if (it > 1) 1..it else 3..4 })
    println(xs.flatMap { x -> if (x > 1) return@flatMap 0 until x; x downTo 0 })
    println(sequenceOf(1, 2).flatMap { 1..it }.toList())
    println(xs.map { 1 until it }.size)
    println(xs.flatMapIndexed { i, x -> when (i) { 0 -> x..5; else -> (1..9 step 2) } })
}
