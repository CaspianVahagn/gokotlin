// P-650: `<`, `in a..b` and the stdlib functions over a `T : Comparable<T>` that is a Double or a Float order by `compareTo` (NaN is the greatest, -0.0 is less than 0.0), in an inlined body too.
inline fun <T : Comparable<T>> inside(x: T, a: T, b: T) = x in a..b
inline fun <T : Comparable<T>> below(x: T, a: T, b: T) = x in a..<b
inline fun <T : Comparable<T>> clamp(x: T, a: T, b: T) = x.coerceIn(a, b)
inline fun <T : Comparable<T>> atLeast(x: T, a: T) = x.coerceAtLeast(a)
inline fun <T : Comparable<T>> larger(a: T, b: T) = maxOf(a, b)
inline fun <T : Comparable<T>> smaller(a: T, b: T) = if (a > b) b else a
inline fun <T : Comparable<T>> List<T>.top(): T { var m = this[0]; for (x in this) if (x > m) m = x; return m }
inline fun <T : Comparable<T>> held(x: T, a: T, b: T): String { val r = a..b; return "${x in r} ${x !in r} ${r.isEmpty()} $r" }
inline fun <T : Comparable<T>> heldOpen(x: T, a: T, b: T): String { val r = a..<b; return "${x in r} ${x !in r} ${r.isEmpty()}" }
fun <T : Comparable<T>> insideFn(x: T, a: T, b: T) = x in a..b
fun main() {
    val nan = Double.NaN
    val z = 0.0
    println("${inside(nan, z, nan)} ${inside(-z, z, 1.0)} ${inside(1.0, z, nan)} ${insideFn(nan, z, nan)} ${insideFn(-z, z, 1.0)}")
    println("${below(1.0, z, nan)} ${below(-z, z, 1.0)}")
    println("${clamp(-z, z, 1.0)} ${clamp(nan, z, 1.0)} ${atLeast(-z, z)} ${larger(1.0, nan)} ${larger(-z, z)} ${smaller(nan, 1.0)} ${smaller(z, -z)}")
    println("${listOf(1.0, nan, 2.0).top()} ${listOf(-0f, 0f).top()} ${inside(Float.NaN, 0f, Float.NaN)} ${clamp(-0f, 0f, 1f)}")
    println("${held(nan, z, nan)} | ${held(1.0, -z, z)} | ${held(z, z, -z)} | ${heldOpen(z, -z, z)} | ${heldOpen(-z, -z, z)} | ${held(2, 1, 3)} | ${held("b", "a", "c")}")
    val r = z..nan
    println("${nan in r} ${1.0 !in r} ${r.isEmpty()} ${-z in z..1.0} ${nan !in z..1.0} ${-z in z..<1.0}")
    println("${inside(3, 1, 5)} ${clamp("b", "c", "d")} ${larger('a', 'b')}")
}
