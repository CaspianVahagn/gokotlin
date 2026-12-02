package kotlin.comparisons

// `maxOf` / `minOf` of two values (P-24 sweep): inline comparisons. Doubles: `a < b` is IEEE, so a NaN is not told apart as in Kotlin (use `kotlin.math.max` for that).

public inline fun maxOf(a: Int, b: Int): Int = if (a > b) a else b

public inline fun minOf(a: Int, b: Int): Int = if (a < b) a else b

public inline fun maxOf(a: Long, b: Long): Long = if (a > b) a else b

public inline fun minOf(a: Long, b: Long): Long = if (a < b) a else b

public inline fun maxOf(a: Double, b: Double): Double = if (a > b) a else b

public inline fun minOf(a: Double, b: Double): Double = if (a < b) a else b

public inline fun <T : Comparable<T>> maxOf(a: T, b: T): T = if (a > b) a else b

public inline fun <T : Comparable<T>> minOf(a: T, b: T): T = if (a < b) a else b
