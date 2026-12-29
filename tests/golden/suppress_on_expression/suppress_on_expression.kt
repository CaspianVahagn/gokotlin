// P-819: `@Suppress` and `@OptIn` stand on an expression or a statement too, an annotation of the program with the target `EXPRESSION` and the retention `SOURCE` as well
@RequiresOptIn
annotation class Risky

@Risky
fun doubled(n: Int): Int = n * 2

@Target(AnnotationTarget.EXPRESSION)
@Retention(AnnotationRetention.SOURCE)
annotation class Checked

fun size(x: Any): Int {
    val s = @Suppress("UNCHECKED_CAST") (x as String)
    return s.length
}

fun first(xs: List<Int>): Int {
    @Suppress("USELESS_ELVIS")
    return xs.firstOrNull() ?: 0
}

fun main() {
    val n = @OptIn(Risky::class) doubled(2)
    println(n)
    @OptIn(Risky::class)
    println(doubled(3))
    println(@Checked size("four"))
    println(first(listOf(7)))
    @Suppress("UNREACHABLE_CODE")
    run { println("run") }
    listOf(1, 2).forEach @Suppress("NAME_SHADOWING") { println(it) }
}
