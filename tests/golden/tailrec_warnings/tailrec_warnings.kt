// P-514: the three warnings about `tailrec` functions, which Kotlin 2.5 reports from its backends
tailrec fun none(n: Int): Int = n + 1
tailrec fun part(n: Int): Int = if (n == 0) 0 else 1 + part(n - 1)
tailrec fun both(n: Int): Int = when { n == 0 -> 0; n % 2 == 0 -> both(n - 1); else -> 1 + both(n - 1) }
tailrec fun inTry(n: Int): Int {
    if (n == 0) return 0
    return try { inTry(n - 1) } catch (e: IllegalStateException) { -1 }
}
class T(val next: T?) {
    tailrec fun last(): T = if (next == null) this else next.last()
    tailrec fun other(o: T, n: Int): Int = if (n == 0) 0 else o.other(this, n - 1)
}
fun main() {
    tailrec fun local(n: Int): Int = if (n == 0) 7 else 1 + local(n - 1)
    println("${none(1)} ${part(3)} ${both(5)} ${inTry(3)} ${T(T(null)).last().next == null} ${local(2)} ${T(null).other(T(null), 3)}")
}
