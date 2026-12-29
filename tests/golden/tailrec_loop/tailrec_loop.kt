// P-807: the tail calls of a `tailrec` function are rounds of a loop, at any depth and from any tail position
const val DEEP = 50_000_000

tailrec fun sum(n: Int, acc: Long): Long = if (n == 0) acc else sum(n - 1, acc + n)
tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
tailrec fun rot(a: Int, b: Int, c: Int, n: Int): String { if (n == 0) return "$a $b $c"; return rot(b, c, a, n - 1) }
tailrec fun down(n: Int) { if (n > 0) down(n - 1) }
tailrec fun downPrint(n: Int) { if (n > 0) { print("$n "); downPrint(n - 1) } else println("end") }
tailrec fun unitExpr(n: Int): Unit = if (n > 0) unitExpr(n - 1) else println("unitExpr")
tailrec fun unitWhen(n: Int) { when { n == 0 -> println("zero"); n % 2 == 0 -> unitWhen(n - 2); else -> unitWhen(n - 1) } }
tailrec fun unitReturn(n: Int) { if (n > 3) { unitReturn(n - 1); return }; if (n == 3) return unitReturn(0); println("unitReturn $n") }
tailrec fun elvisReturn(xs: List<Int?>, i: Int): Int { val x = xs[i] ?: return elvisReturn(xs, i + 1); return x * 10 + i }
tailrec fun all(xs: List<Int>, i: Int): Boolean = i >= xs.size || xs[i] > 0 && all(xs, i + 1)
tailrec fun any(xs: List<Int>, i: Int): Boolean = i < xs.size && (xs[i] < 0 || any(xs, i + 1))
tailrec fun andDeep(n: Int): Boolean = n >= 0 && (n == 0 || andDeep(n - 1))
tailrec fun sw(n: Int, s: String): String = when (n) { 0 -> s; 1, 2 -> sw(0, s + "a"); 3 -> { val t = s + "b"; sw(1, t) } else -> sw(n - 1, s) }
tailrec fun loops(n: Int, acc: Int): Int {
    for (i in 1..3) {
        for (j in 1..3) if (i * j == 4 && n > 0) return loops(n - 1, acc + i * 10 + j)
        if (i == 3) break
    }
    var k = 0
    while (true) { when (k) { 5 -> return acc + k; 3 -> if (n < 0) return loops(-n, acc) else k++; else -> k++ } }
}
tailrec fun doW(n: Int, acc: Int): Int { var i = 0; do { i++; if (i == 2 && n > 0) return doW(n - 1, acc + i); if (i == 1) continue } while (i < 4); return acc + i }
tailrec fun loop(loop: Int, x: Int): Int { loop@ while (true) { for (i in 0..5) { if (i == 3) break@loop; if (loop > 3) return loop(loop - 1, x + i) } }; return if (loop == 0) x else loop(loop - 1, x + 1) }
tailrec fun evenOdd(n: Int): Boolean { if (n < 2) { if (n == 0) return true else return false } else { return evenOdd(n - 2) } }
tailrec fun noParams(): Int { cnt++; return if (cnt > 5) cnt else noParams() }
var cnt = 0
// a call that Kotlin does not count stays one: it is in a lambda, in a `try`, or not the last thing
tailrec fun inLambda(n: Int, xs: List<Int>): Int { xs.forEach { if (it == n) return inLambda(n - 1, xs) }; if (n < 0) return n; return inLambda(n - 2, xs) }
tailrec fun mixed(n: Int): Int = if (n <= 0) 0 else if (n % 2 == 0) mixed(n - 1) else 1 + mixed(n - 1)
tailrec fun afterTry(n: Int, acc: Int): Int { val x = try { if (n % 3 == 0) error("x") else n } catch (e: IllegalStateException) { -n }; return if (n == 0) acc + x else afterTry(n - 1, acc + x) }
tailrec fun tailTry(n: Int): Int { if (n > 0) return tailTry(n - 1); return try { error("boom$n") } catch (e: IllegalStateException) { e.message!!.length } finally { print("fin ") } }

fun main() {
    println(sum(DEEP, 0)); println(gcd(1071, 462)); println(rot(1, 2, 3, 4)); println(andDeep(DEEP)); println(evenOdd(DEEP)); down(DEEP)
    downPrint(3); unitExpr(5); unitWhen(7); unitReturn(6); println(elvisReturn(listOf(null, null, 4), 0))
    println("${all(listOf(1, 2, 3), 0)} ${all(listOf(1, -2, 3), 0)} ${any(listOf(1, -2), 0)} ${any(listOf(1), 0)}")
    println("${sw(6, "")} ${loops(2, 0)} ${loops(-1, 0)} ${doW(2, 0)} ${loop(5, 0)} ${noParams()}")
    println("${inLambda(9, listOf(3, 5, 6))} ${mixed(6)} ${afterTry(7, 0)}"); println(tailTry(3))
    tailrec fun local(n: Int, acc: Int): Int = if (n == 0) acc else local(n - 1, acc + 1)
    println(local(DEEP, 0))
    var seen = 0
    tailrec fun localUnit(n: Int) { seen += n; if (n > 0) localUnit(n - 1) }
    localUnit(4); println(seen)
    tailrec fun unused(n: Int): Int = if (n == 0) 0 else unused(n - 1)
}
