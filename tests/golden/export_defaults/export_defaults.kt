// export mode (the .export marker), P-38: a function with default parameters is exported with its full signature; @GoOverloads adds one variant per trailing-default
// prefix (`ParseUser2`, `ParseUser1`), whose defaults are evaluated like the call-site fill-in does

import gokotlin.GoName
import gokotlin.GoOverloads

fun trace(label: String, v: Int): Int {
    println("default $label")
    return v
}

@GoOverloads
fun parseUser(s: String, strict: Boolean = false, limit: Int = trace("limit", 10)): Int {
    val n = if (strict) s.length * 2 else s.length
    return if (n > limit) limit else n
}

// no @GoOverloads: only the full signature is in the Go code
fun scale(a: Int, factor: Int = 3): Int = a * factor

// a default that reads an earlier parameter; @GoName names the full function and the variants derive from it
@GoOverloads
@GoName("Render")
fun render(text: String, width: Int = text.length + 2, fill: String = "." + trace("fill", 1)): String = text.padEnd(width, fill[0])

@GoOverloads
fun String.loud(times: Int = trace("times", 2)): String = uppercase().repeat(times)

class Counter(var n: Int) {
    @GoOverloads
    fun add(by: Int = trace("by", 1), times: Int = 1): Int {
        n += by * times
        return n
    }
}

// the variants of a @Throws function have the wrapper too
@GoOverloads
@Throws(IllegalArgumentException::class)
fun divide(a: Int, b: Int = 1): Int {
    require(b != 0) { "zero" }
    return a / b
}

// The variants are for Go consumers only (the frontend does not know them): `main` calls the functions as Kotlin does, which fills the defaults in the same way
fun main() {
    println(parseUser("abcdef", true, 5))
    println(parseUser("abcdef", true))
    println(parseUser("abc"))
    println(scale(2))
    println(render("ab"))
    println(render("ab", 6))
    println("hi".loud())
    val c = Counter(0)
    println(c.add())
    println(c.add(2, 3))
    println(divide(8))
}
