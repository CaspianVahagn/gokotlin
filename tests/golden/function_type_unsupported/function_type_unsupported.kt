// Q47 (P-17): reflection on functions is not a goal (ADR-0021): a callable reference is a plain Go func, it has no name.
fun log(n: Int): Int = n

fun main() {
    val r = ::log
    println(r.name)
}
