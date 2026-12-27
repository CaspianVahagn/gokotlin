// P-673: a range that may be null has no Go type: only a safe call written at its use compiles
fun kept(xs: List<Int>?) {
    val r = xs?.indices
    println(r)
}

fun result(xs: List<Int>?): IntRange? = xs?.indices

fun compared(xs: List<Int>?): Boolean = xs?.indices == null

fun stored(xs: List<Int>?) = listOf(xs?.indices)

fun orText(xs: List<Int>?) = println(xs?.indices ?: "none")

fun branch(xs: List<Int>?, b: Boolean) = println(if (b) xs?.indices else null)

fun main() {
    kept(null)
}
