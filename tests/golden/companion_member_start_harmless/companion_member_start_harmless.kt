// P-887: what keeps its Go: arguments that nobody can see being evaluated, a start that nobody can see, and a member that starts the class first anyway
fun log(s: String): Int { println(s); return s.length }
fun boom(s: String): Int = throw IllegalStateException(s)

class Loud { companion object { init { println("Loud") }; fun g(n: Int) = n; fun h(a: Int, s: String) = a + s.length; var v = 0; val w = 3; var s = "" } }
class Quiet { companion object { val xs = listOf(1, 2); fun g(n: Int) = n + xs[0]; var v = 0 } }
class None { companion object { const val K = 2; fun g(n: Int) = n * K } }
data class P(val x: Int, val y: Int) { fun norm() = x * x + y * y; fun sum(): Int { var s = 0; for (i in 0..x) s += i; return s }; override fun toString() = "P$x" }
fun pure(n: Int, m: Int = 2) = n * m
fun step(n: Int): Int { var c = n; for (k in 0..<8) c = if (c and 1 == 1) (c shr 1) xor 0xEDB88 else c shr 1; return c }

// the start only fills a table: an index that fails before it is the same program
class Crc { companion object { private val table = IntArray(256) { step(it) }; fun update(c: Int, b: Int) = table[(c xor b) and 0xff] xor (c shr 8) } }

fun crc(bytes: List<Int>): Int {
    var c = 0xffffff
    for (i in bytes.indices) c = Crc.update(c, bytes[i])
    return c
}

fun values(xs: List<Int>, p: P, s: String, m: Map<String, Int>, o: String?): Int =
    Loud.g(pure(3)) + Loud.g(p.norm()) + Loud.g(p.sum()) + Loud.g(m["a"] ?: 0) + Loud.g(o?.length ?: 1) + Loud.g(xs.sum()) + Loud.g(xs.map { it + 1 }.size) + Loud.g(if (s == "x") 1 else 2) +
        Loud.h(1, s.trim().uppercase()) + Loud.h(2, "$s $p") + Loud.h(3, xs.filter { it > 1 }.sorted().joinToString())

fun sum(ns: IntArray, p: P): Int {
    var s = 0
    for (i in ns.indices) s += Loud.g(i * 2 + p.x)
    for (i in 0..<3) { Loud.v = i + p.y; Loud.v += i; Loud.v++ }
    return s + Loud.h(p.x, "a$s") + Loud.g(p.copy(x = 4).x)
}

fun main() {
    println(values(listOf(1, 2, 3), P(1, 2), " s ", mapOf("a" to 1), null))
    println(sum(intArrayOf(1, 2, 3), P(1, 2)))
    println(crc(listOf(1, 2, 3)))
    Loud.v += log("compound")
    Loud.s += "x${log("compound string")}"
    println(Loud.g(Loud.w + log("read first")))
    println(Loud.g(Loud.g(1)))
    println("${Loud.v} ${Loud.s}")
    println(Quiet.g(log("quiet")))
    Quiet.v = log("quiet write")
    println(None.g(log("none")))
}
