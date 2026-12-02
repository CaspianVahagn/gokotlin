package kotlin.ranges

// `coerceIn` / `coerceAtLeast` / `coerceAtMost` (S2-10): inline comparisons. A `min` above the `max` of `coerceIn` throws in Kotlin
// (IllegalArgumentException, S4); here it returns `min` (documented in dialect.md).

public inline fun Int.coerceAtLeast(minimumValue: Int): Int = if (this < minimumValue) minimumValue else this

public inline fun Int.coerceAtMost(maximumValue: Int): Int = if (this > maximumValue) maximumValue else this

public inline fun Int.coerceIn(minimumValue: Int, maximumValue: Int): Int =
    if (this < minimumValue) minimumValue else if (this > maximumValue) maximumValue else this

public inline fun Long.coerceAtLeast(minimumValue: Long): Long = if (this < minimumValue) minimumValue else this

public inline fun Long.coerceAtMost(maximumValue: Long): Long = if (this > maximumValue) maximumValue else this

public inline fun Long.coerceIn(minimumValue: Long, maximumValue: Long): Long =
    if (this < minimumValue) minimumValue else if (this > maximumValue) maximumValue else this

public inline fun Double.coerceAtLeast(minimumValue: Double): Double = if (this < minimumValue) minimumValue else this

public inline fun Double.coerceAtMost(maximumValue: Double): Double = if (this > maximumValue) maximumValue else this

public inline fun Double.coerceIn(minimumValue: Double, maximumValue: Double): Double =
    if (this < minimumValue) minimumValue else if (this > maximumValue) maximumValue else this

// The generic forms for any `Comparable` (P-10, Q84): `String`, a class of the program that implements `Comparable`. The `Int`, `Long` and `Double`
// functions above are the more specific overloads; the comparison of a `T : Comparable<T>` is `compareTo` (`rt.Compare` at run time, ADR-0003).

public inline fun <T : Comparable<T>> T.coerceAtLeast(minimumValue: T): T = if (this < minimumValue) minimumValue else this

public inline fun <T : Comparable<T>> T.coerceAtMost(maximumValue: T): T = if (this > maximumValue) maximumValue else this

public inline fun <T : Comparable<T>> T.coerceIn(minimumValue: T, maximumValue: T): T =
    if (this < minimumValue) minimumValue else if (this > maximumValue) maximumValue else this
