// P-142: chains with a lambda that fails the effect gate keep one loop per stage, so the order of the effects is Kotlin's.
fun log(x: Int): Int {
    println("log $x")
    return x
}

fun main() {
    val xs = listOf("a", "b")
    // effects in both stages: f a, f b, m a, m b
    val r = xs.filter {
        println("f $it")
        true
    }.map {
        println("m $it")
        it.uppercase()
    }
    println(r)

    // `!!` may throw
    val ys = listOf<Int?>(1, 2, 3)
    println(ys.map { it!! * 2 }.filter { it > 2 })

    // division by a value that may be zero
    val d = 1
    println(listOf(2, 4).map { 8 / (it - d) }.filter { it > 2 })

    // a user function call
    println(listOf(1, 2, 3).map { log(it) }.filter { it > 1 })

    // return@filter
    println(listOf(1, 2, 3).filter {
        if (it > 1) return@filter true
        false
    }.map { it * 2 })

    // a write to an outer var: the map reads it after the whole filter ran
    var calls = 0
    println(listOf(1, 2, 3).filter {
        calls++
        it > 1
    }.map { it + calls })
}
