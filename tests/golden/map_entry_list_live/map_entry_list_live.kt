// P-630: the value of an entry is live in the functions of `m.entries` too, also in those that walk a list of them by index, after a write, a removal and a write before a removal.

fun f0() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.filter { e -> m["a"] = 2; e.value == 2 })
    println(m)
}
fun f1() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.map { e -> m["a"] = 3; "$e" })
    println(m)
}
fun f2() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.map { e -> m["a"] = 4; e })
    println(m)
}
fun f3() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.mapIndexed { i, e -> m["a"] = 5; e.value + i })
    println(m)
}
fun f4() {
    val m = mutableMapOf("a" to 1)
    m.entries.forEachIndexed { i, e -> m["a"] = 6; println(e.value) }
    println(m)
}
fun f5() {
    val m = mutableMapOf("a" to 1)
    m.entries.forEach { e -> m["a"] = 7; println("$e ${e.value}") }
    println(m)
}
fun f6() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.filterNot { e -> m["a"] = 8; e.value != 8 })
    println(m)
}
fun f7() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.flatMap { e -> m["a"] = 9; listOf(e.value) })
    println(m)
}
fun f8() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.mapNotNull { e -> m["a"] = 10; e.value })
    println(m)
}
fun f9() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.find { e -> m["a"] = 11; e.value == 11 })
    println(m)
}
fun f10() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.first { e -> m["a"] = 12; e.value == 12 })
    println(m)
}
fun f11() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.last { e -> m["a"] = 13; e.value == 13 }.value)
    println(m)
}
fun f12() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.count { e -> m["a"] = 14; e.value == 14 })
    println(m)
}
fun f13() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.any { e -> m["a"] = 15; e.value == 15 })
    println(m)
}
fun f14() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.indexOfFirst { e -> m["a"] = 16; e.value == 16 })
    println(m)
}
fun f15() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.fold(0) { a, e -> m["a"] = 17; a + e.value })
    println(m)
}
fun f16() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.sortedByDescending { e -> m["a"] = 18; e.value }.map { it.value })
    println(m)
}
fun f17() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.associateBy { e -> m["a"] = 19; e.value }.values)
    println(m)
}
fun f18() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.sumOf { e -> m["a"] = 21; e.value })
    println(m)
}
fun f19() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.maxOf { e -> m["a"] = 22; e.value })
    println(m)
}
fun f20() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.joinToString(";") { e -> m["a"] = 23; "$e" })
    println(m)
}
fun f21() {
    val m = mutableMapOf("a" to 1)
    println(m.toList().map { (k, v) -> m["a"] = 27; v })
    println(m)
}
fun f22() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.takeWhile { e -> m["a"] = 28; e.value == 28 })
    println(m)
}
fun f23() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.map { e -> m.remove("a"); e.value })
    println(m)
}
fun f24() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.filter { e -> m.clear(); e.value == 1 })
    println(m)
}
fun f25() {
    val m = mutableMapOf("a" to 1)
    println(m.map { e -> m.remove(e.key); e.value })
    println(m)
}
fun f26() {
    val m = mutableMapOf("a" to 1)
    println(m.map { e -> m -= "a"; e.value })
    println(m)
}
fun f27() {
    val m = mutableMapOf("a" to 1)
    println(m.map { e -> drop(m); e.value })
    println(m)
}
fun f28() {
    val m = mutableMapOf("a" to 1)
    val f: () -> Unit = { m.clear() }; println(m.map { e -> f(); e.value })
    println(m)
}
fun f29() {
    val m = mutableMapOf("a" to 1)
    println(m.map { e -> m["a"] = 40; m.remove("a"); e.value })
    println(m)
}
fun f30() {
    val m = mutableMapOf("a" to 1)
    println(m.map { e -> m["a"] = 41; drop(m); e.value })
    println(m)
}
fun f31() {
    val m = mutableMapOf("a" to 1)
    println(m.map { e -> m["a"] = 42; println(e.value); m.remove("a"); e })
    println(m)
}
fun f32() {
    val m = mutableMapOf("a" to 1)
    for (e in m) { m["a"] = 44; m.remove("a"); println(e.value); break }
    println(m)
}
fun f33() {
    val m = mutableMapOf("a" to 1)
    for (e in m) { val x = e; m.remove("a"); println("$x ${e.value}"); break }
    println(m)
}
fun f34() {
    val m = mutableMapOf("a" to 1)
    for ((k, v) in m) { m.remove(k); println(v); break }
    println(m)
}
fun f35() {
    val m = mutableMapOf("a" to 1)
    m.forEach { e -> m[e.key] = e.value + 1; val v = e.value; m.remove(e.key); println("$v ${e.value}") }
    println(m)
}
fun f36() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.map { e -> m["a"] = 45; m.remove("a"); e.value })
    println(m)
}
fun f37() {
    val m = mutableMapOf("a" to 1)
    println(m.map { e -> if (e.value == 1) m.remove("a") else m.put("a", 3); e.value })
    println(m)
}
fun f38() {
    val m = mutableMapOf("a" to 1)
    println(m.map { e -> Init(m); e.value })
    println(m)
}
fun f39() {
    val m = mutableMapOf("a" to 1)
    println(m.map { e -> Holder(m).v; e.value })
    println(m)
}
fun f40() {
    val m = mutableMapOf("a" to 1)
    println(m.map { e -> Holder(m).w = 5; e.value })
    println(m)
}
fun f41() {
    val m = mutableMapOf("a" to 1)
    println(m.map { e -> W(m) + 1; e.value })
    println(m)
}
fun f42() {
    val m = mutableMapOf("a" to 1)
    println(m.map { e -> W(m)[0]; e.value })
    println(m)
}
fun f43() {
    val m = mutableMapOf("a" to 1)
    val l = lazy { m["a"] = 61; 1 }; println(m.map { e -> l.value; e.value })
    println(m)
}
fun f44() {
    val m = mutableMapOf("a" to 1)
    println(m.entries.map { e -> Init(m); e.value })
    println(m)
}
fun f45() {
    val m = mutableMapOf("a" to 1)
    for (e in m.entries) { Init(m); println(e.value) }
    println(m)
}
fun f46() {
    val m = mutableMapOf("a" to 1)
    println(m.map { e -> Init(m); m.remove("a"); e.value })
    println(m)
}
fun drop(m: MutableMap<String, Int>) { m.remove("a") }
class Init(m: MutableMap<String, Int>) { init { m["a"] = 700 } }
class Holder(val m: MutableMap<String, Int>) {
    val v: Int get() { m["a"] = 701; return 1 }
    var w: Int = 0
        set(x) { m["a"] = 702; field = x }
}
class W(val m: MutableMap<String, Int>) {
    operator fun plus(n: Int): Int { m["a"] = 703; return n }
    operator fun get(n: Int): Int { m["a"] = 704; return n }
}
data class K(val a: Int)
fun nulls() {
    val m = mutableMapOf<String, Int?>("a" to 5)
    println(m.map { e -> m["a"] = null; e.value })
    m["a"] = 5
    println(m.map { e -> m["a"] = null; m.remove("a"); e.value })
    val h = mutableMapOf(K(1) to 1)
    println(h.map { e -> h[K(1)] = 2; h.remove(K(1)); e.value })
    h[K(1)] = 1
    println(h.entries.map { e -> h.remove(K(1)); e.value })
}
fun main() {
    f0()
    f1()
    f2()
    f3()
    f4()
    f5()
    f6()
    f7()
    f8()
    f9()
    f10()
    f11()
    f12()
    f13()
    f14()
    f15()
    f16()
    f17()
    f18()
    f19()
    f20()
    f21()
    f22()
    f23()
    f24()
    f25()
    f26()
    f27()
    f28()
    f29()
    f30()
    f31()
    f32()
    f33()
    f34()
    f35()
    f36()
    f37()
    f38()
    f39()
    f40()
    f41()
    f42()
    f43()
    f44()
    f45()
    f46()
    nulls()
}
