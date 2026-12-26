// P-650: `==` and `<` of a type parameter that is a Double or a Float are Kotlin's `equals` and `compareTo` (NaN equals NaN, 0.0 is not -0.0), in an inlined body too;
// two operands that Kotlin knows as Doubles compare as IEEE.
inline fun <T> eq(a: T, b: T) = a == b
inline fun <T> ne(a: T, b: T) = a != b
inline fun <T : Any> eqNull(a: T?, b: T?) = a == b
inline fun <T : Any> eqMixed(a: T?, b: T) = a == b
inline fun <T : Any> neMixed(a: T, b: T?) = a != b
inline fun <T : Comparable<T>> less(a: T, b: T) = a < b
inline fun <T : Comparable<T>> order(a: T, b: T) = a.compareTo(b)
inline fun <reified T> both(xs: List<Any?>, v: T) = xs.count { it is T && it == v }
inline fun <T, K> same(a: T, b: T, key: (T) -> K) = key(a) == key(b)
inline fun <T> pick(a: T, b: T) = when (a) { b -> "same"; else -> "other" }
fun <T> smart(a: T, b: T) = a is Double && b is Double && a == b
fun <T : Comparable<T>> smartLess(a: T, b: T) = a is Double && b is Double && a < b
fun smartAny(a: Any, b: Any) = a is Double && b is Double && a == b

class Cell<T>(var v: T) {
    inline fun update(n: T, changed: (T) -> Unit) { if (v != n) { v = n; changed(n) } }
}

inline fun <T> List<T>.at(v: T): Int {
    for (i in indices) if (this[i] == v) return i
    return -1
}

fun main() {
    val nan = Double.NaN
    val zero = 0.0
    for ((a, b) in listOf(nan to nan, zero to -zero, 1.5 to 1.5, nan to 1.5)) {
        println("${eq(a, b)} ${ne(a, b)} ${same(a, b) { it }} ${pick(a, b)} ${less(a, b)} ${order(a, b)}")
        val x: Double? = a
        val y: Double? = b
        println("${eq(x, y)} ${eqNull(x, y)} ${eqMixed(x, b)} ${neMixed(a, y)} ${eqMixed(null, b)}")
        println("${smart(a, b)} ${smartLess(a, b)} | ${smartAny(a, b)} ${a == b} ${x == y} ${a < b}")
    }
    val f = Float.NaN
    println("${eq(f, f)} ${eq(0f, -0f)} ${eqMixed<Float>(f, f)} ${less(-0f, 0f)} ${f == f}")
    // beside a constant that is neither zero nor NaN the two agree
    println("${eq(zero, 1.5)} ${ne(nan, 2.0)} ${eq(zero, 0.0)}")
    // no other type changes
    println("${eq(3, 3)} ${eq("a", "b")} ${ne('c', 'c')} ${less(1, 2)} ${eqMixed<Int>(4, 4)}")

    val xs = listOf(1.0, nan, zero, -zero)
    println("${xs.at(nan)} ${xs.at(-zero)} ${xs.count { eq(it, nan) }} ${xs.count { it == nan }} ${both<Double>(listOf(nan, 1, nan), nan)}")
    var changes = 0
    val cell = Cell(nan)
    cell.update(nan) { changes++ }
    cell.update(zero) { changes++ }
    cell.update(-zero) { changes++ }
    println(changes)
    println("${(-zero).coerceIn(0.0..1.0)} ${2f.coerceIn(0f..1f)}")
}
