import go.math.*
import go.net.*
import go.strings.*

fun main() {
    // several results without an error: a Pair / Triple, or the variables directly
    val (whole, frac) = modf(3.25)
    println("$whole $frac")
    val (before, after, found) = cut("key=value", "=")
    println("$before|$after|$found")
    val (_, rest, ok) = cut("no separator", "=")
    println("$rest|$ok")

    val pair = frexp(8.0)
    println("${pair.first} ${pair.second}")
    val cut = cut("a:b", ":")
    println(cut.first + cut.third)

    // an error among them: thrown, or a Result
    val (host, port) = splitHostPort("localhost:8080")
    println("$host $port")
    println(splitHostPortResult("localhost").isFailure)
    val both = splitHostPortResult("example.org:80").getOrNull()
    println(both)
    try {
        splitHostPort("no port")
    } catch (e: GoError) {
        println(e.message)
    }
}
