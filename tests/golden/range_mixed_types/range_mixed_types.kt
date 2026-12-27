// P-714: ranges of two integer types (`1..n` with `n: Long`), loops, values, `in` and visible extreme ends
const val TEN = 10

fun sum(n: Long): Long { var s = 0L; for (i in 1..n) s += i; return s }
fun down(n: Long): Long { var s = 0L; for (i in n downTo 1) s += i; return s }
fun up(n: Long): Long { var s = 0L; for (i in 0 until n) s += i; return s }
fun open(n: Long): Long { var s = 0L; for (i in 0..<n) s += i; return s }
fun intEnd(a: Long, n: Int): Long { var s = 0L; for (i in a..n) s += i; return s }
fun intStart(a: Int, n: Long): Long { var s = 0L; for (i in a..n) s += i; return s }
fun bytes(b: Byte, s: Short): Int { var t = 0; for (i in b..s) t += i; return t }
fun shorts(b: Short, s: Short): Int { var t = 0; for (i in b until s) t += i; return t }
fun downBytes(b: Byte, s: Byte): Int { var t = 0; for (i in b downTo s) t = t * 10 + i; return t }
fun stepped(n: Long): String = buildString { for (i in 1..n step 3) append("$i "); for (i in (1..n).reversed()) append("$i,"); for (i in n downTo 1 step 2) append("$i;") }
fun has(i: Int, n: Long) = i in 1L..n
fun hasNot(i: Int, n: Long) = i !in 0 until n
fun hasLong(x: Long, a: Int, b: Int) = x in a..b
fun hasByte(x: Byte) = x in 0..100
fun hasShort(x: Short, lo: Byte, hi: Byte) = x in lo..hi
fun inByte(x: Byte, lo: Byte, hi: Byte) = x in lo..hi
fun next(): Int { println("next"); return 3 }
fun big(): Long { println("big"); return 5L }
fun ends() { var c = 0; for (i in (Long.MAX_VALUE - 2)..Long.MAX_VALUE) c++; for (i in 5..Long.MAX_VALUE) { c++; if (c > 6) break }; val k = 2; for (i in Long.MIN_VALUE + k downTo Long.MIN_VALUE) c++; println(c) }
fun extreme(n: Int) { var c = 0; for (i in n..Long.MAX_VALUE) { c++; if (c > 3) break }; for (i in n downTo Long.MIN_VALUE) { c++; if (c > 6) break }; println(c) }
fun vals(n: Long) { val r = 1..n; println(r); println(r.first + r.last); println(3 in r); println(r.count()); for (i in r) print(i); println(); println(r.map { it * 2 }) }
fun stored(x: Long, i: Int) { val r = 1..10; val l = 1L..10L; println(x in r); println(i in l); println(i !in l) }
fun nearInt(end: Int = Int.MAX_VALUE) { var c = 0; for (i in (Int.MAX_VALUE - 1L)..end) c++; println(c) }
fun main() {
    stored(5L, 11); nearInt()
    println(sum(10)); println(down(10)); println(up(10)); println(open(10)); println(intEnd(-3L, 4)); println(intStart(3, 8L))
    println(bytes(1, 300)); println(shorts(-3, 4)); println(downBytes(3, 1)); println(stepped(8))
    println(has(3, 5)); println(hasNot(3, 5)); println(hasLong(7, 1, 9)); println(hasByte(101)); println(hasByte(-1)); println(hasShort(3, 1, 4)); println(inByte(3, 1, 4))
    println((1..5L).toList()); println((5L downTo 1).toList()); println((1L until 4).map { it + 1 }); println((1.toByte()..3.toByte()).toList()); println((1..TEN.toLong()).sum())
    for (i in next()..big()) println(i)
    for (i in big() downTo next()) println(i)
    println(next() in 1L..big())
    ends(); extreme(5); vals(4)
    val x = 3
    when (x) { in 1L..2L -> println("low"); in 3 until 10L -> println("mid"); else -> println("high") }
    var m = 2L
    for (i in 0 until m) { m = 5L; print(i) }
    println()
    for (i in 1..sum(3)) print(i)
    println()
    for ((idx, v) in (1..3L).withIndex()) print("$idx=$v ")
    println()
    println((1..100L).filter { it % 7 == 0L }.sumOf { it })
}
