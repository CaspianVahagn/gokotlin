import go.os
import go.strconv

// P-749: the text of a Go `error` value that is no exception of the program is its Error(), as Go prints it (it was `NumError@<hash>`), wherever Kotlin asks
// for the text: println, a template, toString(), a list, a data class, a StringBuilder. An exception keeps Kotlin's text.

data class Report(val step: String, val cause: Any?)

fun <T> show(x: T) = println("generic $x")

fun failure(): GoError? = try {
    strconv.atoi("x")
    null
} catch (e: GoError) {
    e
}

fun main() {
    val e = failure()!!
    println(e.err)
    println("template ${e.err}")
    println(e.err.toString())
    println("concat " + e.err)
    println(listOf(e.err, os.errNotExist))
    println(mapOf("k" to e.err))
    println(Report("parse", e.err))
    println(e.err to 1)
    println(listOf(e.err, e.err).joinToString("; "))
    println(StringBuilder().append(e.err).append('!').toString())
    show(e.err)
    val any: Any = e.err
    println(any)
    println(any.toString())
    var none: Any? = null
    println("$none")

    // an exception keeps Kotlin's text
    println("$e")
    println(listOf<Any>(e, IllegalStateException("boom")))

    // a Go error type of the standard library, statically typed
    try {
        os.open("/does/not/exist")
    } catch (f: GoError) {
        val path: Any = f.err
        println(path)
        println("${f.err}")
    }
}
