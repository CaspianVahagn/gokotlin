// P-829: nested `map` with `let` / `?.let` in the lambda; the compile time doubled with every block around an expression and the compiler did not end
fun rows(all: List<List<List<Int>?>?>): List<List<List<Int>?>?> = all.map { xs -> xs?.let { it.map { v -> v?.let { it.map { n -> n + 1 } } } } }

fun main() {
    println(listOf<List<List<Int>?>?>(null).map { xs -> xs?.let { it.map { v -> v?.let { it.map { 1 } } } } })
    println(rows(listOf(null, listOf(null, listOf(1, 2)), emptyList())))
    val deep = listOf(listOf(listOf(listOf(listOf(1, 2), listOf(3)))))
    println(deep.map { a -> a.let { it.map { b -> b.let { it.map { c -> c.let { it.map { d -> d.let { it.map { e -> e * 2 } } } } } } } } })
    val total = deep.map { a -> a.let { it.map { b -> b.run { map { c -> c.let { it.sumOf { d -> d.sum() } } } } } } }
    println(total)
}
