// Q124 (P-17): a class that implements Iterable is an Iterable value now (golden iterable_values); a Set is a Go map, not a slice, and stays reported.
fun main() {
    val xs: Iterable<Int> = setOf(1, 2)
}
