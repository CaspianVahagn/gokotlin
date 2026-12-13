// P-271: the vararg argument of an inline function is converted like the vararg of any call: a spread whose elements `rt.WidenList` cannot convert into the
// element type stays a diagnostic at the spread (see vararg_spread_widen_unsupported).
@Suppress("NOTHING_TO_INLINE")
inline fun vaIter(vararg xs: Iterable<Int>): Int = xs.size

fun main() {
    val lists = arrayOf(listOf(1), listOf(2))
    println(vaIter(*lists))
}
