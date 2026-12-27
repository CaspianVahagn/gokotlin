// P-700: a loop whose end is no constant, but may be the last value of its type as the source shows it, ends there too; the last lines are loops that stay plain.
fun end() = Int.MAX_VALUE
fun bottom(): Int { return Int.MIN_VALUE }
class Lim(val max: Long = Long.MAX_VALUE, var hi: Long) { val top = Long.MAX_VALUE; val got get() = Long.MAX_VALUE - 1
    fun n(): Int { var n = 0
    for (i in top - 1..top) n++
    for (i in got - 1..got) n++
    for (i in got - 1..got step 2) n++
    return n } }
fun first(from: Long, to: Long = Long.MAX_VALUE): Long { for (i in from..to) { if (i % 7 == 3L) return i }
    return -1 }
fun small(to: Long = Long.MAX_VALUE): Long { var s = 0L
    for (i in 0L..to) { if (i % 2 == 0L) continue; if (i > 9) break; s += i }
    return s }
fun small3(to: Long = Long.MAX_VALUE): Long { var s = 0L
    for (i in 0L..to step 3) { if (i % 2 == 0L) continue; if (i > 19) break; s += i }
    return s }
fun down(to: Long = Long.MIN_VALUE): Long { var s = 0L
    for (i in 5L downTo to) { if (i < -5) break; s = s * 3 + i }
    return s }
fun orMax(n: Long?): Int {
    var c = 0; val e = n ?: Long.MAX_VALUE
    for (i in e - 2..e) c++
    return c
}
fun wh(b: Boolean): Int {
    var c = 0
    for (i in Long.MAX_VALUE - 4..(if (b) Long.MAX_VALUE else Long.MAX_VALUE - 2)) c++
    return c
}
fun u(): Int {
    var c = 0; val m = ULong.MAX_VALUE
    for (i in m - 2uL..m) { c++; if (c > 9) break }
    for (i in m - 3uL..m step 2L) { c++; if (c > 9) break }
    for (i in 0uL..m) { c++; if (c > 13) break } 
    return c
}
fun empty(to: Long = Long.MAX_VALUE): Int {
    var c = 0
    for (i in 5L..to) { c++; if (c > 3) break }
    return c
}
fun full(a: Long = Long.MIN_VALUE, b: Long = Long.MAX_VALUE): Int {
    var c = 0
    for (i in a..b) { c++; if (c > 3) break }
    for (i in b downTo a) { c++; if (c > 7) break }
    for (i in a..b step 5) { c++; if (c > 13) break }
    return c
}
fun nested(): String { val sb = StringBuilder(); val m = Long.MAX_VALUE; outer@ for (i in m - 1..m) { for (j in m - 1..m) { if (j == i) continue@outer; sb.append(m - i).append(m - j).append(' ') } }
    return sb.toString() }
fun clos(): List<Long> { val fs = ArrayList<() -> Long>(); val m = Long.MAX_VALUE
    for (i in m - 2..m) fs.add { m - i }
    return fs.map { it() } }
fun narrow(): Int { val a: Byte = 125; val b: Byte = 127; val s: Short = Short.MAX_VALUE; var c = 0
    for (i in a.toInt()..b.toInt()) { c++; if (c > 9) break }
    for (i in 32766..s.toInt()) { c++; if (c > 19) break }
    return c
}
fun chars(): Int {
    var c = 0; val m = Char.MAX_VALUE
    for (x in '\uFFFD'..m) { c++; if (c > 9) break }; val z = '\u0000'
    for (x in '\u0002' downTo z) { c++; if (c > 19) break }
    return c
}
fun ex(): Int {
    var c = 0; val m = Long.MAX_VALUE
    for (i in m - 5..<m step 3) { c++; if (c > 9) break }
    for (i in m - 5..<m) { c++; if (c > 19) break }
    return c
}
val list = (Long.MAX_VALUE.let { it - 2 }..Long.MAX_VALUE).toList()
fun plain(n: Int, xs: List<Int>): Int {
    var c = 0; val last = n * 2
    for (i in 0..n) c++
    for (i in 0 until n) c++
    for (i in 1..last) c++
    for (i in n downTo 0) c++
    for (i in xs.indices) c++
    for (i in 0..n step 2) c++
    return c
}
fun main() {
    println(plain(4, listOf(1, 2)))
    var n = 0
    for (i in end() - 2..end()) { n++; if (n > 5) break }
    for (i in bottom() + 2 downTo bottom()) { n++; if (n > 9) break }
    println(n)
    println(Lim(hi = 4).n())
    println(first(Long.MAX_VALUE - 1)); println(first(Long.MAX_VALUE - 20) - Long.MAX_VALUE); println(first(5, 3)); println(first(5, 9)); println(first(5, 10))
    println(small()); println(small(3)); println(small(-1)); println(small3()); println(small3(9)); println(small3(10)); println(small3(-10))
    println(down()); println(down(3)); println(down(7))
    println(orMax(null)); println(orMax(3)); println(wh(true)); println(wh(false)); println(u())
    println(empty()); println(empty(4)); println(empty(5)); println(empty(6)); println(full()); println(full(3, 2)); println(full(2, 3))
    println(nested()); println(clos()); println(narrow()); println(chars()); println(ex()); println(list)
    val e = Long.MAX_VALUE
    println((e - 2..e).toList()); println((e - 2..e).map { e - it }); println((e - 3..e step 2).toList()); println((e - 2..e).reversed().toList())
    println((e - 2..e).count()); println((e - 2..e).count { it > 5 }); println((e - 2..e).filter { it != e }.size)
    println((e - 2..e).asSequence().map { e - it }.toList()); println((e - 2..e).associateWith { e - it }.size); println((e - 2..e).sumOf { e - it })
    println((e - 2..e).withIndex().map { it.index }); println((e - 2..e).chunked(2)); println((e - 2..e).windowed(2)); println((e - 2..e).zip(1..5))
    println((e - 2..e).joinToString { (e - it).toString() }); println((e - 2..e).fold(0L) { a, b -> a + e - b }); (e - 2..e).forEach { print(e - it) }; println()
    val it = (e - 2..e).iterator(); while (it.hasNext()) print(e - it.next()); println()
    println((e - 2..e).any { it == 0L }); println((e - 2..e).toSet()); println((e - 2..e).maxOrNull()); println((e - 2..e).groupBy { it % 2 }.size)
}
