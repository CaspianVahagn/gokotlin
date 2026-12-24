// P-482 (Q1191): an operand that can fail does so before the operands behind it run. Go runs the calls of an expression before an operator or an
// index of it, so an integer division by something that is no non-zero constant, before a later call, is a statement of its own. The expected output is
// that of Kotlin/JVM 2.4.21 (e() logs that it ran).

var log = StringBuilder()
fun e(): Int { log.append("e "); return 0 }
fun f(a: Any?, b: Any?) {}
class Box(var x: Int, val y: Int) { fun m(a: Int, b: Int) {} }
class Late { lateinit var s: String }
fun nb(): Box? = null

fun t(name: String, g: () -> Unit) {
    log = StringBuilder()
    try { g(); println("$name ran $log") } catch (e: ArithmeticException) { println("$name AE $log") }
    catch (e: IndexOutOfBoundsException) { println("$name IOOBE $log") }
    catch (e: NullPointerException) { println("$name NPE $log") }
    catch (e: ClassCastException) { println("$name CCE $log") }
    catch (e: Exception) { println("$name other $log") }
}

fun main() {
    val p = 0
    val xs = listOf(1)
    val arr = IntArray(1)
    val i = 5
    val s = "ab"
    val a: Any = "x"
    val m = mapOf(1 to 2)
    val box = Box(1, 0)
    val none: Box? = nb()
    t("div") { f(5 / p, e()) }
    t("rem") { f(5 % p, e()) }
    t("ldiv") { f(5L / p.toLong(), e()) }
    t("udiv") { f(5u / p.toUInt(), e()) }
    t("nested") { f(1 + 5 / p, e()) }
    t("field") { f(box.x / box.y, e()) }
    t("bin") { val r = 5 / p + e(); println(r) }
    t("bin2") { println(listOf(5 / p, e())) }
    t("tpl") { println("${5 / p} ${e()}") }
    t("plus") { println("a" + (5 / p) + e()) }
    t("pair") { println((5 / p) to e()) }
    t("cmp") { if (5 / p > e()) println("gt") }
    t("method") { box.m(5 / p, e()) }
    t("recvArg") { Box(5 / p, 1).m(e(), 1) }
    t("assignIdx") { arr[5 / p] = e() }
    t("assignIdx2") { arr[i] = e() }
    t("compound") { arr[i] += e() }
    t("assignField") { box.x = 5 / p + e() }
    t("compoundDiv") { var q = 10; q /= p; e() }
    t("elem") { f(xs[i], e()) }
    t("aelem") { f(arr[i], e()) }
    t("sub") { f(s.substring(i), e()) }
    t("sub2") { f(s.substring(1, i), e()) }
    t("cr") { f(arr.copyOfRange(0, i), e()) }
    t("sublist") { f(xs.subList(0, i), e()) }
    t("cast") { f(a as Int, e()) }
    t("mapbang") { f(m[5]!!, e()) }
    t("bang") { f(none!!.x, e()) }
    t("bangs") { f(none!!, e()) }
    t("late") { val l = Late(); f(l.s, e()) }
    t("str") { f(s[i], e()) }
    t("arg3") { f(xs.indexOf(5 / p), e()) }
    t("vararg") { println(intArrayOf(5 / p, e()).size) }
    t("named") { f(b = e(), a = 5 / p) }
    t("elvis") { val n: Int? = 5; f((n ?: 1) / p, e()) }
    t("whenarg") { f(if (p == 0) 1 / p else 2, e()) }
    t("lambda") { val g = { x: Int, y: Int -> x + y }; g(5 / p, e()) }
    t("ctor") { Box(5 / p, e()) }
    t("defarg") { d(5 / p, e()) }
    t("defarg2") { d(5 / p) }
    t("sub3") { f(s.substring(i) + "a", e()) }
    t("idxdiv") { f(xs[0] / p, e()) }
    t("shortc") { f(Box(1, 2).y / p, e()) }
    t("ret") { val (u, v) = (5 / p) to e(); println(u + v) }
    t("chain") { listOf(1).map { 5 / p }.plus(e()) }
    t("sbapp") { StringBuilder().append(5 / p).append(e()) }
    t("add") { val l = mutableListOf<Int>(); l.add(5 / p); e() }
    t("mput") { val mm = mutableMapOf<Int, Int>(); mm[5 / p] = e() }
    t("mput2") { val mm = mutableMapOf<Int, Int>(); mm[1] = 5 / p + e() }
    t("sublistIdx") { f(xs.subList(5 / p, 1), e()) }
    t("size") { f(IntArray(0 - i), e()) }
    t("plain") { plain(7, 2) }
}
fun d(a: Int, b: Int = e()) {}

// no temporary: a constant divisor, or nothing that runs behind the division
fun plain(a: Int, b: Int) {
    f(a / 2, e())
    f(e(), a % b)
    f(a / b, 1)
    println(5.0 / a + e())
}
