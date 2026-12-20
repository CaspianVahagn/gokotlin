import go.errors.`is`
import go.errors.unwrapResult
import go.fmt.errorfResult
import go.fmt.println as goPrintln
import go.fmt.sprintf
import go.io.eof
import go.io.errUnexpectedEOF

// P-404 (Q797): a GoError that goes into a Go parameter of type `any` (the `...any` of fmt) is the Go error it wraps, as for a parameter of type
// `error`: `%v` / `%s` print Go's text, `%w` wraps the Go error itself, `%T` is its Go type. A Kotlin exception is a Go `error` of its own, whose
// text is Kotlin's `toString` (`Broken: disk gone`); a value typed `Exception` / `Throwable` is unwrapped at run time when it holds a GoError.
// An `Any` holding a GoError stays the Kotlin object, whose Go text (`Error()`) is the text of the wrapped error too (P-413); its `toString` is `GoError: EOF`.

class Broken(message: String) : Exception(message)

var calls = 0

fun next(): Int {
    calls++
    return calls
}

fun goErrorOf(f: () -> Unit): GoError {
    try {
        f()
    } catch (e: GoError) {
        return e
    }
    error("no Go error")
}

fun describe(t: Throwable?): String = sprintf("%v|%T", t, t)

fun main() {
    // the triage case
    val e = eof!!
    goPrintln(sprintf("read: %v", e))
    // (the triage repro had `sprintf("read: %w", e)`, which go vet rejects: %w is for fmt.Errorf)
    goPrintln(errorfResult("read: %w", e).exceptionOrNull()?.message)
    goPrintln(sprintf("read: %s", eof))
    goPrintln(sprintf("%T", e))
    goPrintln(e)
    goPrintln("text:", eof, 7)

    // %w wraps the Go error: the text has no "GoError: ", errors.Is and a sentinel compare after errors.Unwrap hold
    val wrapped = errorfResult("truncated after %d bytes: %w", 0, errUnexpectedEOF).exceptionOrNull() as GoError
    goPrintln(wrapped.message)
    goPrintln(`is`(wrapped, errUnexpectedEOF), `is`(wrapped, eof))
    val inner = unwrapResult(wrapped).exceptionOrNull()
    goPrintln(inner == errUnexpectedEOF, sprintf("%T", inner))
    val twice = errorfResult("outer: %w", wrapped).exceptionOrNull() as GoError
    goPrintln(twice.message, `is`(twice, errUnexpectedEOF))

    // a Kotlin exception is an error of its own: its text is Kotlin's toString, %w wraps the object
    val boom = Broken("disk gone")
    goPrintln(sprintf("%v / %s", boom, boom))
    val wrappedBoom = errorfResult("io: %w", boom).exceptionOrNull() as GoError
    goPrintln(wrappedBoom.message)

    // a GoError typed as Exception / Throwable is unwrapped at run time; a Kotlin exception there stays itself, null is Go's nil
    val asException: Exception = e
    goPrintln(sprintf("%v|%T", asException, asException))
    goPrintln(describe(e))
    goPrintln(describe(boom))
    goPrintln(describe(null))
    try {
        throw errUnexpectedEOF!!
    } catch (x: Exception) {
        goPrintln("caught:", x)
    }

    // a smart cast to GoError counts; an Any holding a GoError is the Kotlin object, whose Error() is the Go text (P-413)
    val s: Any = e
    goPrintln(sprintf("%v", s))
    if (s is GoError) goPrintln(sprintf("%v", s))
    println("kotlin: $e / $s / ${e.message}")

    // null and !! keep their meaning, arguments are evaluated once and in order
    val none: GoError? = null
    goPrintln(sprintf("%v", none))
    try {
        goPrintln(sprintf("%v", none!!))
    } catch (x: NullPointerException) {
        goPrintln("npe")
    }
    goPrintln(sprintf("%d %v %d", next(), goErrorOf { throw eof!! }, next()))
}
