package lib

class Reader(val base: Int) {
    @Throws(IllegalArgumentException::class)
    fun read(s: String): Int = if (s == "") throw IllegalArgumentException("empty") else s.length + base
    companion object { fun of(n: Int) = Reader(n) }
}
data class Vec(val x: Int) { fun <T> tag(t: T): String = "$t$x" }

fun Vec.scaled(k: Int) = Vec(x * k)

@Throws(IllegalArgumentException::class)
fun parse(s: String): Int = if (s == "") throw IllegalArgumentException("none") else s.length

fun <T> run(f: () -> T): T = f()
val limit = 3
var count = 0
fun <T> same(x: T): T = x
fun touch(n: Int) { count += n }
