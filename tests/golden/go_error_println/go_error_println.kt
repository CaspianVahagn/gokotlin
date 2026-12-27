import go.fmt.println as goPrintln
import go.io.eof
import go.strconv.atoi
import kotlin.test.assertEquals

// P-750: println and print of a value whose static type may hold a GoError (GoError, Exception, Throwable and their nullable forms, type parameters bounded by
// them) print Kotlin's text, as "$e" does. Any other exception keeps `fmt.Println(e)`: its Error() is the same text. A Go function gets the Go error.

class Failed(reason: String) : Exception(reason)

fun <E : Exception> bounded(e: E) {
    println(e)
}

fun <T : GoError> boundedNullable(e: T?) {
    println(e)
}

fun main() {
    val e: GoError = eof!!
    val ex: Exception = e
    val t: Throwable = e
    val goError: GoError? = e
    val exception: Exception? = e
    val none: Throwable? = null

    println("$e")
    println(e)
    print(e)
    println()
    println(ex)
    println(t)
    print(t)
    println()
    println(goError)
    println(exception)
    println(none)
    bounded(e)
    boundedNullable(e)

    val sb = StringBuilder()
    sb.append(e).append(t)
    sb.appendLine(ex)
    println(sb)
    println(listOf(t, ex).joinToString())
    listOf(t).forEach(::println)
    listOf(t).forEach { println(it) }
    t.let(::println)
    runCatching { throw e }.onFailure(::println)
    try {
        error(t)
    } catch (x: IllegalStateException) {
        println(x.message)
    }
    try {
        atoi("x")
    } catch (x: Exception) {
        println(x)
    }
    try {
        atoi("y")
    } catch (x: Throwable) {
        println(x)
    }

    try {
        assertEquals<Throwable>(e, IllegalStateException("other"))
    } catch (x: AssertionError) {
        println(x.message)
    }

    // no GoError: the Go stays fmt.Println
    val state = IllegalStateException("state")
    val runtime: RuntimeException = state
    val failed = Failed("failed")
    println(state)
    println(runtime)
    println(failed)
    println(Exception("made here"))

    // a Go function takes the Go error
    goPrintln(e)
    goPrintln(t)
}
