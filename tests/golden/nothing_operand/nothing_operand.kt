// P-496: an operand of type `Nothing` ends the expression around it: what Kotlin evaluates before it runs, the call does not
fun fail(): Nothing = throw IllegalStateException("f")
class P(var n: Int) { val m: Int = n }
class Q(val n: Int, val s: String)
var top = 1
fun t1(): Int { throw fail() }
fun t2(): Int = if (fail()) 1 else 2
fun t3(b: Boolean): Boolean = b && fail()
fun t4(b: Boolean): Boolean = b || fail()
fun t5() { top = fail() }
fun t6() { val p = P(1); p.n = fail() }
fun t7(xs: MutableList<Int>) { xs.add(fail()) }
fun t8(xs: MutableList<Int>) { xs[0] = fail() }
fun t9(m: Map<String, Int>): Int = m["a"] ?: fail()
fun u1(): Q = Q(1, fail())
fun u2(): String = listOf(1, 2).joinToString { if (it > 1) fail() else "a" }
fun u3(): Int { var i = 0; while (true) { i++; if (i > 3) listOf(i, fail()) } }
fun u4(): Int { for (i in 1..3) { println(i); println("$i" + fail()) }; return 1 }
fun u5(): Int = when (val x = 1 + 1) { 2 -> maxOf(x, fail()); else -> 3 }
fun u6(): String? = null?.toString() ?: "x${fail()}"
fun u7(): Int { try { return minOf(1, fail()) } finally { println("fin") } }
fun u8(): Int { try { println(listOf(1, fail())) } catch (e: IllegalStateException) { return 8 }; return 9 }
fun u9(): Pair<Int, Int> = 1 to fail()
fun v1(): Int { val f: () -> Int = { listOf(fail()).size }; return f() }
fun v2(): Any = object { val z = 1 }.let { listOf(it, fail()) }
fun v3(b: Boolean): Int { if (b) println(listOf<Any>(fail())) else return 3; return 4 }
fun v4(s: String?): Int { val n = s?.length ?: return -1; return n + 1 }
fun v5(xs: List<Int>): Int { for (x in xs) { val y = maxOf(x, if (x > 2) break else x); println(y) }; return 5 }
fun v6(xs: List<Int>): Int = xs.map { it + (if (it > 2) return@map 0 else 1) }.sum()
fun v7(xs: List<Int>): Int { xs.forEach { println(listOf(it, return@forEach)) }; return 7 }
fun v8(xs: List<Int>): Int { for (x in xs) { println(listOf(x, continue)) }; return 8 }
fun v9(): Int { println(listOf(1, return 9)) }
fun h(name: String, f: () -> Any?) { try { println("$name ${f()}") } catch (e: IllegalStateException) { println("$name ! ${e.message}") } }
fun main() {
    h("t1") { t1() }; h("t2") { t2() }; h("t3") { t3(false) }; h("t3t") { t3(true) }; h("t4") { t4(true) }; h("t4f") { t4(false) }
    h("t5") { t5() }; h("t6") { t6() }; h("t7") { t7(mutableListOf()) }; h("t8") { t8(mutableListOf(1)) }; h("t9") { t9(mapOf()) }
    h("u1") { u1() }; h("u2") { u2() }; h("u3") { u3() }; h("u4") { u4() }; h("u5") { u5() }; h("u6") { u6() }; h("u7") { u7() }; h("u8") { u8() }; h("u9") { u9() }
    h("v1") { v1() }; h("v2") { v2() }; h("v3") { v3(true) }; h("v3f") { v3(false) }; h("v4") { v4(null) }; h("v5") { v5(listOf(1, 2, 3, 4)) }; h("v6") { v6(listOf(1, 2, 3)) }
    h("v7") { v7(listOf(1, 2)) }; h("v8") { v8(listOf(1, 2)) }; h("v9") { v9() }
    h("w1") { w1() }; h("w2") { w2() }; h("w3") { w3() }; h("w4") { w4(1) }; h("w4f") { w4(2) }; h("w5") { w5(1) }; h("w5f") { w5(2) }; h("w6") { w6(1) }; h("w6f") { w6(2) }; h("w6t") { w6(3) }
    h("w9") { w9(1) }; h("w9f") { w9(2) }
    println(top)
}
fun w1() { while (fail()) { println("no") } }
fun w2() { var i = 0; do { i++; println("do $i"); if (i == 1) continue; println("no") } while (fail()) }
fun w3() { var i = 0; do { i++; println("do $i") } while (fail()) }
fun w4(n: Int): Int = when { n == 1 -> 1; fail() -> 2; else -> 3 }
fun w5(n: Int): Int { if (n == 1) { return 1 } else if (fail()) return 2; return 4 }
fun w6(n: Int): Boolean = n > 1 && (n > 2 || fail()) && n < 9
fun w9(n: Int): Int = when (n) { 1 -> 5; fail() -> 6; else -> 7 }
