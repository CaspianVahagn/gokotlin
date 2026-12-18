// Q884: destructuring a Go call with several values and an `error` where every component is `_` evaluates the call (and throws on its error) but
// declares nothing that is never read: `val (_, _) = g.readRune()` is the call as a statement, `rt.Must2(g.ReadRune())` with its results dropped.
import go.io.RuneReader
import go.strings.newReader

fun skipOne(g: RuneReader) {
    val (_, _) = g.readRune()
}

fun secondOnly(g: RuneReader): Int {
    val (_, n) = g.readRune()
    return n
}

fun main() {
    val r = newReader("héllo")
    skipOne(r)
    println(secondOnly(r))
    skipOne(r)
    val (c, _) = r.readRune()
    println(c)
    try {
        skipOne(newReader(""))
    } catch (e: Exception) {
        println("eof")
    }
}
