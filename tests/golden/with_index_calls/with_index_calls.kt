// P-808: the other functions on `withIndex()` of a list whose lambda has effects; these stopped with the message of the loop
fun note(s: String): Int { println(s); return 1 }

data class At(val index: Int, val value: Int)

fun main() {
    val xs = listOf(3, 1, 2)
    println(xs.withIndex().any { (i, x) -> note("any $i") >= x })
    println(xs.withIndex().all { (i, x) -> note("all $i") <= x })
    println(xs.withIndex().none { (i, x) -> note("none $i") > x + i })
    println(xs.withIndex().count { note("count ${it.index}") == it.value })
    println(xs.withIndex().sumOf { note("sumOf ${it.index}") * it.value })
    println(xs.withIndex().fold(0) { sum, (i, x) -> note("fold $i") + sum + x })
    println(xs.withIndex().associate { (i, x) -> note("associate $i"); x to i }[2])
    println(xs.withIndex().groupBy({ note("groupBy ${it.index}") }, { it.value }))
    println(xs.withIndex().map { (i, x) -> note("map $i") + x })
    println(xs.withIndex().filter { note("filter ${it.index}") == it.value })
    println(xs.withIndex().first { note("first ${it.index}") == it.value }.index)
    // `fold` takes the list that the variable has before its argument runs
    var ys = listOf(1, 2)
    println(ys.withIndex().fold(run { ys = listOf(9); 0 }) { sum, (i, x) -> note("$i $x") + sum })
    // the way out of `toSet()` and `distinct()`, which are refused
    println(xs.withIndex().map { (i, x) -> At(i, x) }.toSet().size)
    println(xs.withIndex().distinctBy { it.value % 2 }.map { it.index })
}
