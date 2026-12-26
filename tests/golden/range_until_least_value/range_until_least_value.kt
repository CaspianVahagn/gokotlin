// P-649 (Q1125): `a until b` with a variable `b` that holds the smallest value of its type is the empty range `1..0`, as a value, reversed and in a loop.
fun desc(n: Int, a: Int): String {
    val r = a until n
    val s = a..<n step 2
    val v = (a until n).reversed()
    val w = v step 2
    val x = v.reversed()
    return "${r.first} ${r.last} ${r.isEmpty()} ${r.count()} $r | ${s.first} ${s.last} ${s.isEmpty()} ${s.count()} $s | ${v.first} ${v.last} ${v.step} ${v.isEmpty()} ${v.count()} $v | " +
        "${w.first} ${w.last} ${w.count()} $w | ${x.first} ${x.last} ${x.count()} ${x.isEmpty()} $x"
}
fun descL(n: Long, a: Long): String {
    val r = a until n
    val v = (a until n).reversed()
    return "${r.first} ${r.last} ${r.isEmpty()} ${r.count()} $r | ${v.first} ${v.last} ${v.step} ${v.isEmpty()} ${v.count()} $v ${(a..<n step 3).last}"
}
fun descC(n: Char, a: Char): String {
    val r = a until n
    val v = (a until n).reversed()
    return "${r.first.code} ${r.last.code} ${r.isEmpty()} ${r.count()} | ${v.first.code} ${v.last.code} ${v.step} ${v.isEmpty()} ${v.count()} ${(a..<n step 3).last.code}"
}
fun loops(n: Int, a: Int) {
    for (i in a until n) print("$i ")
    print("| ")
    for (i in a..<n step 2) print("$i ")
    print("| ")
    for (i in (a until n).reversed()) { if (i == 3) continue; print("$i ") }
    print("| ")
    outer@ for (i in (a until n).reversed() step 2) { for (j in 0 until 2) { if (i == 2) continue@outer; print("$i ") } }
    print("| ")
    for (i in (a until n).reversed().reversed()) print("$i ")
    print("| ")
    val r = (a until n).reversed()
    for (i in r) print("$i ")
    println((a until n).map { it * 2 }.toString() + (a until n).reversed().map { it * 2 } + (a until n).reversed().toList() + (a until n).toList() + (a until n).sum())
    println((a until n).firstOrNull().toString() + (a until n).lastOrNull() + (a until n).reversed().firstOrNull() + (a until n).indexOf(3) + listOf(1, 2, 3).zip(a until n) + listOf(1, 2, 3).zip((a until n).reversed()))
}
fun loopsL(n: Long, a: Long) {
    for (i in a until n) print("$i ")
    for (i in (a until n).reversed()) print("$i ")
    println((a until n).toList())
}
fun loopsC(n: Char, a: Char) {
    for (i in a until n) print("$i ")
    for (i in (a until n).reversed()) print("$i ")
    println((a until n).toList())
}
fun size(xs: List<Int>, s: String) {
    val n = xs.size
    println((0 until n).last)
    println((0 until n + 1).count())
    println("${0 until xs.size} ${(0..<s.length).reversed()} ${(0 until n * 2 - 1).first}")
    for (i in (0 until n).reversed()) print(i)
    for (i in (0 until xs.size - 1).reversed()) print(i)
    println()
}
fun f(s: String, n: Int): Int { print("$s "); return n }
fun main() {
    var least = Int.MIN_VALUE
    for (n in listOf(4, 5, 0, least)) for (a in listOf(0, 1, 7)) { println(desc(n, a)); loops(n, a) }
    println(desc(least, least))
    println((least until least).count())
    for (n in listOf(4L, 0L, Long.MIN_VALUE)) for (a in listOf(0L, 7L)) { println(descL(n, a)); loopsL(n, a) }
    for (n in listOf('d', 'a', '\u0000')) for (a in listOf('a', 'c')) { println(descC(n, a)); loopsC(n, a) }
    println((5 until Int.MIN_VALUE).reversed().first)
    println((5 until Int.MIN_VALUE).reversed())
    for (i in (5 until Int.MIN_VALUE).reversed()) print(i)
    size(listOf(1, 2, 3), "abc")
    println((5 until least) == (3 until 3))
    println((5 until least) == (5..Int.MAX_VALUE))
    println(3 in (0 until least))
    for (i in (f("a", 1) until f("b", 4)).reversed()) print("$i ")
    for (i in (f("a", 1)..f("b", 4)).reversed()) print("$i ")
    for (i in (f("a", 4) downTo f("b", 1)).reversed()) print("$i ")
    for (i in (f("a", 0) until f("b", least)).reversed()) print("$i ")
    println()
    try { println((0 until least).random()) } catch (e: NoSuchElementException) { println(e.message) }
    try { println((5 until least).first()) } catch (e: NoSuchElementException) { println("none") }
}
