import go.errors.*
import go.os.*
import go.strconv.*

fun main() {
    println(atoi("41") + 1)
    println(atoiResult("x").isFailure)
    println(atoiResult("17").getOrNull())
    try {
        atoi("x")
    } catch (e: GoError) {
        println("caught: " + e.message)
        println("err: " + (e.err != null))
        println("cause: " + e.cause)
    }
    try {
        readFile("/nonexistent/file.txt")
    } catch (e: GoError) {
        println(`is`(e, errNotExist))
        println(`is`(e, errExist))
    }
    println(chdirResult("/nonexistent/dir").isFailure)
    chdir(".")
    println(parseInt("7f", 16, 64))
    println(parseInt("zz", 10, 64))
    println("unreachable")
}
