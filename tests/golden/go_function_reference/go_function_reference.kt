// P-661: references to functions and methods of Go packages, also those that return an error.
import go.strings.toUpper
import go.strings.contains as has
import go.strconv.atoi
import go.net.url.URL
import go.net.url.parse
import go.time.Duration
import go.path.filepath.base
import go.strings.newReader

fun main() {
    println(listOf("a", "b").map(::toUpper))
    println(listOf("ab").zip(listOf("b"), ::has))
    println(listOf("1", "2").map(::atoi))
    try { println(listOf("x").map(::atoi)) } catch (e: GoError) { println(e.message) }
    val u = parse("http://h/p?q=1")
    val port = u::port
    println(port() + "|")
    println(listOf(u).map(URL::string))
    println(listOf(u).map(URL::host))
    val f: (String) -> String = ::base
    println(f("/x/y"))
    val jp = u::isAbs
    println(jp())
    val r = newReader("abc")
    val len = r::len
    println(len())
}
