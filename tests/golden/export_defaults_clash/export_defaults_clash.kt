// export mode (the .export marker): the variants of @GoOverloads are exported names like any other, the clash rule of ADR-0030 #3 applies (P-38)

import gokotlin.GoOverloads

@GoOverloads
fun parseUser(s: String, strict: Boolean = false): Int = if (strict) s.length * 2 else s.length

// the Go name of this function is `ParseUser1`, the name of the variant `parseUser(s)`
fun parseUser1(s: String): Int = s.length + 1

fun main() {
    println(parseUser("abc") + parseUser1("abc"))
}
