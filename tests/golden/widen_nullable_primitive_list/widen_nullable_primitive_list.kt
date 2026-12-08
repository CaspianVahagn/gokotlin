data class Reading(val values: List<Double?>)

fun total(xs: List<Double?>) = xs.size

fun names(xs: List<String?>) = xs.size

fun ints(): List<Int?> = listOf(1, 2, 3)

fun main() {
    println(total(listOf(1.0).mapIndexed { i, _ -> i + 0.5 }))
    val ds: List<Double> = listOf(1.5, 2.5)
    val r = Reading(ds)
    println(r.values)
    println(names(listOf("a", "b")))
    val n: List<Int> = listOf(4, 5)
    val m: List<Int?> = n
    println(m)
    println(ints())
}
