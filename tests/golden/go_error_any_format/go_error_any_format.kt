import go.errors.`is`
import go.errors.unwrapResult
import go.fmt.errorfResult
import go.fmt.println as goPrintln
import go.fmt.sprintf
import go.io.eof

// P-413 (Q1015): the GoError wrapper is a Go error whose text is the Go text, also through an `Any`; Kotlin's toString keeps `GoError: ` + text

fun main() {
    val e = eof!!
    val s: Any = e
    goPrintln(sprintf("%v", s))
    goPrintln(sprintf("%s|%q", s, s))
    // %w wraps the Go error: errors.Is reaches io.EOF
    val wrapped = errorfResult("read: %w", e).exceptionOrNull() as GoError
    goPrintln(wrapped.message)
    goPrintln(`is`(wrapped, eof), unwrapResult(wrapped).exceptionOrNull() == eof)
    // Kotlin's text is unchanged
    println(s)
    println("$s")
    println(s.toString())
    println(e.message)
    println(Exception(e).message)
    println(Exception(e))
    println(runCatching { if (e.message == "x") 1 else throw e })
    // an uncaught-style stack trace keeps the Kotlin form
    println(e.stackTraceToString().lines().first())
}
