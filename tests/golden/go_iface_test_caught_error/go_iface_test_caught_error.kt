import go.context.deadlineExceeded
import go.errors.new as newError
import go.fmt.errorf
import go.fmt.sprintf
import go.net.Error as NetError
import go.net.dial

// P-409 (Q841): a test or cast to a Go interface of a value that may be a GoError (static type `Exception`, `Throwable`, `Any`, `Any?`) tests the value
// first, then the Go error that a GoError wraps: a caught `context.DeadlineExceeded` is a `net.Error`, and the smart cast gives the Go error itself.

fun caught(f: () -> Unit): Exception {
    try {
        f()
    } catch (e: Exception) {
        return e
    }
    error("no exception")
}

// a Kotlin exception class that implements the Go interface is tested as itself (the value first)
class SlowDown(message: String) : Exception(message), NetError {
    override fun timeout(): Boolean = true
    override fun temporary(): Boolean = true
    override fun error(): String = "slow down"
}

// `is` narrows, the method call goes to the Go error
fun timeoutOf(e: Exception): String {
    if (e is NetError) return "net error, timeout " + e.timeout()
    return "not a net error"
}

// `!is` and return: the rest of the function reads the Go error
fun temporaryOf(e: Throwable): String {
    if (e !is NetError) return "-"
    return "temporary " + e.temporary()
}

fun isNet(x: Any?): Boolean = x is NetError

fun notNet(x: Any): Boolean = x !is NetError

fun castTimeout(e: Exception): Boolean = (e as NetError).timeout()

fun safeCastType(e: Exception): String = sprintf("%T", e as? NetError)

fun safeTimeout(x: Any?): Boolean? = (x as? NetError)?.timeout()

fun nullableCast(x: Any?): NetError? = x as NetError?

fun isNetOrNull(x: Any?): Boolean = x is NetError?

// the smart cast to `NetError?` of a value that may be null keeps null
fun netOrNull(x: Any?): NetError? {
    if (x !is NetError?) return null
    return x
}

fun nullableOperand(e: Throwable?): Boolean = e is NetError

// a conjunction narrows too; a stable property of a final class is narrowed like a local
fun timedOut(e: Exception): Boolean = e is NetError && e.timeout()

class Failure(val cause: Exception)

fun causeTimeout(f: Failure): String = if (f.cause is NetError) "cause timeout " + f.cause.timeout() else "cause other"

// in the lambda of an inlined stdlib function: the elements that are (or wrap) a net.Error, as the Go errors (an external interface is no reified type argument,
// so `filterIsInstance<NetError>()` is rejected by Kotlin)
fun netErrors(xs: List<Any>): List<String> = xs.mapNotNull { (it as? NetError)?.let { n -> goType(n) } }

fun goType(n: NetError): String = sprintf("%T", n)

// a `when` whose branches test a Kotlin exception class and the Go interface: the first branch that matches wins
fun kind(e: Throwable): String = when (e) {
    is IllegalStateException -> "illegal state"
    is NetError -> "net error " + e.timeout() + " " + goType(e)
    is GoError -> "other Go error"
    else -> "other"
}

fun main() {
    val deadline = caught { throw deadlineExceeded!! }
    val dialFailed = caught { dial("tcp", "localhost") }
    val plain = caught { newError("plain") }
    val wrapped = caught { errorf("call: %w", deadlineExceeded) }
    val slow = SlowDown("slow down")
    val illegal = IllegalStateException("bad state")

    println(timeoutOf(deadline))
    println(timeoutOf(dialFailed))
    println(timeoutOf(plain))
    println(timeoutOf(slow))
    println(temporaryOf(deadline))
    println(temporaryOf(plain))
    println(temporaryOf(slow))

    // an `Any` that holds the caught GoError
    val held: Any = deadline
    println(isNet(held))
    println(isNet(plain))
    println(isNet(null))
    println(isNet("text"))
    println(notNet(held))
    println(notNet(wrapped))

    println(castTimeout(deadline))
    println(castTimeout(slow))
    println(safeCastType(deadline))
    println(safeCastType(slow))
    println(safeCastType(plain))
    println(safeTimeout(held))
    println(safeTimeout(dialFailed))
    println(safeTimeout(plain))
    println(nullableCast(null) == null)
    println(nullableCast(held)?.timeout())

    println(isNetOrNull(null))
    println(isNetOrNull(plain))
    println(isNetOrNull(held))
    println(netOrNull(null) == null)
    println(netOrNull(plain) == null)
    println(netOrNull(deadline)?.timeout())
    println(nullableOperand(null))
    println(nullableOperand(deadline))
    println(timedOut(deadline))
    println(timedOut(dialFailed))
    println(timedOut(plain))
    println(causeTimeout(Failure(deadline)))
    println(causeTimeout(Failure(plain)))
    println(netErrors(listOf(deadline, plain, slow, "text", dialFailed)))

    println(kind(deadline))
    println(kind(dialFailed))
    println(kind(slow))
    println(kind(illegal))
    println(kind(plain))
    println(kind(wrapped))

    // a Go error that is no net.Error: not unwrapped through `%w` (that is errors.As), the ClassCastException of today
    try {
        println(castTimeout(plain))
    } catch (e: ClassCastException) {
        println("caught: " + e.message)
    }
    try {
        println(nullableCast(wrapped))
    } catch (e: ClassCastException) {
        println("caught: " + e.message)
    }
}
