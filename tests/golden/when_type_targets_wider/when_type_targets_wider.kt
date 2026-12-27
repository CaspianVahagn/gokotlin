// P-742: an `is` branch of a `when` whose Go case would take more values than Kotlin's test is reported
interface Source<T> { fun next(): T }
sealed interface Result2<T>
sealed interface Failed<T> : Result2<T>
class Ok<T> : Result2<T>
class Broken<T> : Failed<T>
class Handle { fun close() {} }

fun comparable(x: Any) = when (x) { is Comparable<*> -> "c"; else -> "?" }
fun source(x: Any) = when (x) { is Source<*> -> "s"; else -> "?" }
fun <T> failed(x: Result2<T>) = when (x) { is Failed<*> -> "failed"; else -> "ok" }
fun closeable(x: Any) = when (x) { is AutoCloseable -> "ac"; else -> "?" }
fun ints(x: Any) = when (x) { is IntArray -> "ints"; else -> "?" }
fun chars(x: Any) = when (x) { is CharArray, is String -> "chars"; else -> "?" }
fun arrayOperand(x: LongArray) = when (x) { is LongArray -> "longs"; else -> "?" }
fun outsideWhen(x: Any) = x is Source<*>

fun main() {}
