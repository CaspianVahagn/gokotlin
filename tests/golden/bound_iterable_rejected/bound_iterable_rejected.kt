// P-720: `T : Iterable` that the body uses as an Iterable is `[T rt.Iterable[int]]`, which a Go slice does not satisfy
fun <T : Iterable<Int>> total(t: T): Int { var s = 0; for (x in t) s += x; return s }

fun main() {
    println(total(listOf(1, 2)))
}
