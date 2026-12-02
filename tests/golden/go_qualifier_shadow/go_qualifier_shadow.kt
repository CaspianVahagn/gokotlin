import go.html.*
import go.path.*

// a local called like the Go package of a call is renamed, it must not hide the import (Q161)
fun describe(path: String): String {
    val dir = dir(path)
    return base(path) + " in " + dir
}

fun main() {
    val path = "a/b/c.txt"
    val html = "<b>bold</b>"
    println(describe(path))
    println(escapeString(html))
    println(ext(path))
}
