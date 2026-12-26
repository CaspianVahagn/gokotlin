import go.context.deadlineExceeded
import go.errors.new as newError
import go.net.Error as NetError

// P-649 (Q1055): a Go interface test or cast of a value of a type parameter whose bounds a GoError satisfies looks into the GoError, as for `Any` and `Throwable` (P-409).

fun caught(f: () -> Unit): Exception {
    try {
        f()
    } catch (e: Exception) {
        return e
    }
    error("no exception")
}

class SlowDown : Exception("slow down"), NetError {
    override fun timeout(): Boolean = false
    override fun temporary(): Boolean = true
    override fun error(): String = "slow down"
}

fun <T> isNet(x: T): Boolean = x is NetError
fun <T> notNet(x: T): Boolean = x !is NetError
fun <T : Throwable> isNetThrowable(x: T): Boolean = x is NetError
fun <T : Exception> isNetException(x: T): Boolean = x is NetError
fun <T : GoError> timeoutOfGoError(x: T): String = if (x is NetError) "timeout ${x.timeout()}" else "no net error"
fun <T, S : T> isNetChained(x: S): Boolean = x is NetError
fun <T : Any> isNetNullable(x: T?): Boolean = x is NetError
fun <T> isNetOrNull(x: T): Boolean = x is NetError?

// the smart cast is the Go error
fun <T> timeoutOf(x: T): String {
    if (x is NetError) return "timeout ${x.timeout()}"
    return "no net error"
}

fun <T : Throwable> timeoutAfterReturn(x: T): String {
    if (x !is NetError) return "no net error"
    return "timeout ${x.timeout()}"
}

fun <T> safeTimeout(x: T?): Boolean? = (x as? NetError)?.timeout()
fun <T> castTimeout(x: T): Boolean = (x as NetError).timeout()
fun <T> nullableCast(x: T): NetError? = x as NetError?

fun <T> kind(x: T): String = when (x) {
    null -> "null"
    is IllegalStateException -> "illegal state"
    is NetError -> "net error ${x.timeout()}"
    is String -> "text $x"
    is Int -> "number $x"
    else -> "other"
}

class Box<T>(val v: T) {
    fun isNet(): Boolean = v is NetError
    fun timeout(): Boolean? = (v as? NetError)?.timeout()
}

fun <T> count(xs: List<T>): Int = xs.count { it is NetError }

inline fun <reified T> isNetInline(x: T): Boolean = x is NetError

fun main() {
    val deadline = caught { throw deadlineExceeded!! }
    val plain = caught { newError("plain") }
    val slow = SlowDown()
    for (e in listOf(deadline, plain, slow, IllegalStateException("x"))) {
        println("${isNet(e)} ${notNet(e)} ${isNetThrowable(e)} ${isNetException(e)} ${isNetChained<Any, Exception>(e)} ${isNetNullable(e)} ${isNetOrNull(e)} ${isNetInline(e)}")
        println("${timeoutOf(e)}, ${timeoutAfterReturn(e)}, ${safeTimeout(e)}, ${kind(e)}, ${Box(e).isNet()} ${Box<Exception?>(e).timeout()}")
    }
    println("${castTimeout(deadline)} ${castTimeout<Any>(slow)} ${nullableCast(deadline)?.timeout()} ${nullableCast<Exception?>(null) == null}")
    println("${isNet(null)} ${isNet("a")} ${isNet(1)} ${isNet<Int?>(1)} ${isNetNullable<Exception>(null)} ${isNetOrNull<Int?>(null)} ${isNetOrNull(1)}")
    println("${kind(null)}, ${kind("a")}, ${kind(1)}, ${kind<Int?>(2)}, ${kind(listOf(1))}")
    println(count(listOf(deadline, plain, slow)))
    println(count(listOf(1, 2)))
    try {
        castTimeout(plain)
    } catch (e: ClassCastException) {
        println("no cast")
    }
    try {
        throw deadlineExceeded!!
    } catch (e: GoError) {
        println(timeoutOfGoError(e))
    }
    try {
        newError("plain")
    } catch (e: GoError) {
        println(timeoutOfGoError(e))
    }
}
