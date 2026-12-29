// P-807: the arguments of a tail call are evaluated as those of any call, in the source order and before a parameter gets its new value
val log = StringBuilder()
fun t(s: String, v: Int): Int { log.append(s); return v }
tailrec fun swap(a: String, b: String, n: Int): String = if (n == 0) "$a$b" else swap(b, a, n - 1)
tailrec fun order(a: Int, b: Int, c: Int): Int = if (a <= 0) a + b + c else order(c = t("c", a - 1), a = t("a", a - 1), b = t("b", b + c))
tailrec fun defs(n: Int, a: Int = n * 2, b: Int = a + n): String = if (n == 0) "$n $a $b" else if (n % 2 == 0) defs(n - 1) else defs(n - 1, b = b + 1)
tailrec fun defSide(n: Int, a: Int = t("A$n", n), b: Int = t("B$a", a)): Int = if (n == 0) a + b else defSide(n - 1, b = t("p", b))
tailrec fun va(vararg xs: Int, n: Int): Int = if (n == 0) xs.sum() else va(*xs, n, n = n - 1)
tailrec fun vaLast(n: Int, vararg xs: Int): String = if (n == 0) xs.joinToString() + xs.size else if (n == 5) vaLast(4) else if (n == 3) vaLast(n - 1, *xs) else vaLast(n - 1, n, *xs)
tailrec fun vaWrite(n: Int, seen: MutableList<IntArray>, vararg xs: Int) {
    seen.add(xs)
    if (n > 0) return vaWrite(n - 1, seen, *xs)
    xs[0] = 99
    println(seen.joinToString { it.joinToString("/") })
}
var g = 0
fun bump(): Int { g++; return g }
tailrec fun global(n: Int, a: Int, b: Int): String = if (n == 0) "$a $b" else global(n - 1, g, bump())
tailrec fun reads(c: Cnt, seen: Int, next: Int): String = if (seen > 3) "$seen $next" else reads(c, c.n, c.n++ + next)
class Cnt(var n: Int)
tailrec fun aliasOrder(a: List<Int>, b: List<Int>, n: Int): String = if (n == 0) "$a $b" else aliasOrder(b, a + n, n - 1)
tailrec fun sameArgs(n: Int, m: MutableList<Int>): Int { if (m.size > n) return m.size; m += 1; return sameArgs(n, m) }
tailrec fun unread(k: Int, x: Any): String { if (x is String) return x; if (x is Int) { val k = "s$x"; if (x > 3) return unread(x, x - 1); return unread(2, k) }; return "?" }
tailrec fun forVar(i: Int, acc: Int): Int { for (i in 1..2) { if (acc > 10) return acc + i; if (acc == 4) return forVar(i, acc + 10 * i) }; return forVar(i + 1, acc + i) }
tailrec fun type(type: Int, func: Int, range: String): String = if (type == 0) "$func$range" else type(type - 1, func + 1, range + "r")
tailrec fun catchName(e: Int, acc: String): String { val s = try { if (e == 2) error("two") else "$e" } catch (e: IllegalStateException) { e.message }; return if (e == 0) acc else catchName(e - 1, acc + s) }
tailrec fun lamName(n: Int, xs: List<Int>): List<Int> = if (n == 0) xs else lamName(n - 1, xs.map { n -> n + 1 })
tailrec fun shadow(n: Int, acc: Int): Int {
    if (n == 0) return acc
    if (n % 2 == 0) { val n = n / 2; val acc = acc + 1; return shadow(n, acc) }
    run { val n = 3; if (n == acc) println("hit") }
    return shadow(n - 1, acc + 100)
}

fun main() {
    println(swap("a", "b", 3)); println(order(3, 1, 1)); println(log); log.clear()
    println(defs(3)); println(defs(4, 1)); println(defSide(3)); println(log)
    println("${va(n = 4)} ${va(7, 8, n = 2)}"); println(vaLast(6, 1)); println(vaLast(2)); println(vaLast(0)); vaWrite(2, ArrayList(), 1, 2)
    println(global(3, 0, 0)); println(reads(Cnt(0), 0, 0)); println(aliasOrder(listOf(), listOf(9), 3)); println(sameArgs(3, arrayListOf()))
    println("${unread(1, 6)} ${forVar(1, 0)} ${type(2, 3, "")} ${catchName(3, "")} ${lamName(3, listOf(1, 2))} ${shadow(20, 0)}")
}
