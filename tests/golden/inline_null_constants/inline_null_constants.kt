// P-488: what a literal `null` of an inlined call decides; the output is that of JVM Kotlin
class C(val n: Int) { fun m() = n }
data class D(val n: Int)
fun eff(s: String): Int { println("eff " + s); return 1 }
fun gen(): Int = 5
inline fun nul(i: Int): Int? { if (i < 0) return null; return i }
inline fun nulC(i: Int): C? { if (i < 0) return null; return C(i) }
inline fun nulD(i: Int): D? = if (i < 0) null else D(i)
inline fun nulS(i: Int): String? = if (i < 0) null else "s$i"
inline fun nulL(i: Int): List<Int>? = if (i < 0) null else listOf(i)
inline fun nulM(i: Int): Map<String, Int>? = if (i < 0) null else mapOf("a" to i)
inline fun nulF(i: Int): (() -> Int)? = if (i < 0) null else ({ i })
inline fun nulA(i: Int): Any? = if (i < 0) null else i
inline fun <T> nulT(i: Int, t: T): T? = when { i < 0 -> null; else -> t }
inline fun <T> id(x: T): T = x
inline fun nest(i: Int): Int? = nul(i) ?: nul(i + 1)
inline fun elv(i: Int): Int = nul(i) ?: -7
fun <T> show(x: T) { println(x) }
fun takeI(x: Int?) { println(x) }
fun sEff(): String { println("sEff"); return "a" }
inline fun e(): Int? { println("in e"); return null }
inline fun eC(): C? { println("in eC"); return null }
inline fun e2(i: Int): Int? { println("in e2"); if (i < 0) return null; return i }
inline fun w(i: Int): String? { when { i < 0 -> return null; i == 0 -> return "" }; return "s" }
inline fun <reified T> isA(x: Any?): Boolean = x is T
inline fun chk(x: Int?): Int = x ?: -1
inline fun chk2(x: C?): Int { if (x == null) return -1; return x.n }
inline fun g(x: Int?, y: Int?): Boolean = x == y
inline fun none(): Nothing? = null
val topNull = nul(-1) == null
val topNotNull = nulC(-1) != null
val topBang: Int = try { nul(-1)!! } catch (e: NullPointerException) { -5 }
val topText = "${nulC(-1)}"
class Holder {
    val f = nul(-1) == null
    val g = nulC(-1)?.n ?: 9
    var h = 0
    init { if (nul(-1) == null) h = 1 }
}
inline fun <T> List<T>.at(index: Int): T? {
    if (index < 0 || index >= size) {
        return null
    }
    return this[index]
}
fun holders() {
    println("$topNull $topNotNull $topBang $topText")
    val k = Holder(); println("${k.f} ${k.g} ${k.h}")
    println(listOf(1, 2).map { nul(-it) == null })
    for (i in 0..1) { if (nul(-1) != null) continue; println(i) }
    var n = 0
    do { n++ } while (nul(-1) != null)
    println(n)
    println(listOf(1).at(-1))
    println(listOf(1).at(-1) == null)
    println(listOf(1).getOrNull(-1))
}
fun row0() { println(nul(-1) == null) }
fun row1() { println(null != nul(-1)) }
fun row2() { if (nul(-1) == null) println("a") else println("b") }
fun row3() { println(when (nul(-1)) { null -> "n"; else -> "e" }) }
fun row4() { println(nul(-1) == nul(-1)) }
fun row5() { println(nul(-1) === null) }
fun row6() { println(nul(gen()) == null) }
fun row7() { println(null != nul(gen())) }
fun row8() { if (nul(gen()) == null) println("a") else println("b") }
fun row9() { println(when (nul(gen())) { null -> "n"; else -> "e" }) }
fun row10() { println(nulC(-1) == null) }
fun row11() { println(null != nulC(-1)) }
fun row12() { if (nulC(-1) == null) println("a") else println("b") }
fun row13() { println(when (nulC(-1)) { null -> "n"; else -> "e" }) }
fun row14() { println(nulC(-1) == nulC(-1)) }
fun row15() { println(nulC(-1) === null) }
fun row16() { println(nulC(gen()) == null) }
fun row17() { println(null != nulC(gen())) }
fun row18() { if (nulC(gen()) == null) println("a") else println("b") }
fun row19() { println(when (nulC(gen())) { null -> "n"; else -> "e" }) }
fun row20() { println(nulD(-1) == null) }
fun row21() { println(null != nulD(-1)) }
fun row22() { if (nulD(-1) == null) println("a") else println("b") }
fun row23() { println(when (nulD(-1)) { null -> "n"; else -> "e" }) }
fun row24() { println(nulD(-1) == nulD(-1)) }
fun row25() { println(nulD(-1) === null) }
fun row26() { println(nulD(gen()) == null) }
fun row27() { println(null != nulD(gen())) }
fun row28() { if (nulD(gen()) == null) println("a") else println("b") }
fun row29() { println(when (nulD(gen())) { null -> "n"; else -> "e" }) }
fun row30() { println(nulS(-1) == null) }
fun row31() { println(null != nulS(-1)) }
fun row32() { if (nulS(-1) == null) println("a") else println("b") }
fun row33() { println(when (nulS(-1)) { null -> "n"; else -> "e" }) }
fun row34() { println(nulS(-1) == nulS(-1)) }
fun row35() { println(nulS(-1) === null) }
fun row36() { println(nulS(gen()) == null) }
fun row37() { println(null != nulS(gen())) }
fun row38() { if (nulS(gen()) == null) println("a") else println("b") }
fun row39() { println(when (nulS(gen())) { null -> "n"; else -> "e" }) }
fun row40() { println(nulL(-1) == null) }
fun row41() { println(null != nulL(-1)) }
fun row42() { if (nulL(-1) == null) println("a") else println("b") }
fun row43() { println(when (nulL(-1)) { null -> "n"; else -> "e" }) }
fun row44() { println(nulL(-1) == nulL(-1)) }
fun row45() { println(nulL(-1) === null) }
fun row46() { println(nulL(gen()) == null) }
fun row47() { println(null != nulL(gen())) }
fun row48() { if (nulL(gen()) == null) println("a") else println("b") }
fun row49() { println(when (nulL(gen())) { null -> "n"; else -> "e" }) }
fun row50() { println(nulM(-1) == null) }
fun row51() { println(null != nulM(-1)) }
fun row52() { if (nulM(-1) == null) println("a") else println("b") }
fun row53() { println(when (nulM(-1)) { null -> "n"; else -> "e" }) }
fun row54() { println(nulM(-1) == nulM(-1)) }
fun row55() { println(nulM(-1) === null) }
fun row56() { println(nulM(gen()) == null) }
fun row57() { println(null != nulM(gen())) }
fun row58() { if (nulM(gen()) == null) println("a") else println("b") }
fun row59() { println(when (nulM(gen())) { null -> "n"; else -> "e" }) }
fun row60() { println(nulF(-1) == null) }
fun row61() { println(null != nulF(-1)) }
fun row62() { if (nulF(-1) == null) println("a") else println("b") }
fun row63() { println(when (nulF(-1)) { null -> "n"; else -> "e" }) }
fun row64() { println(nulF(gen()) == null) }
fun row65() { println(null != nulF(gen())) }
fun row66() { if (nulF(gen()) == null) println("a") else println("b") }
fun row67() { println(when (nulF(gen())) { null -> "n"; else -> "e" }) }
fun row68() { println(nulA(-1) == null) }
fun row69() { println(null != nulA(-1)) }
fun row70() { if (nulA(-1) == null) println("a") else println("b") }
fun row71() { println(when (nulA(-1)) { null -> "n"; else -> "e" }) }
fun row72() { println(nulA(-1) == nulA(-1)) }
fun row73() { println(nulA(-1) === null) }
fun row74() { println(nulA(gen()) == null) }
fun row75() { println(null != nulA(gen())) }
fun row76() { if (nulA(gen()) == null) println("a") else println("b") }
fun row77() { println(when (nulA(gen())) { null -> "n"; else -> "e" }) }
fun row78() { println(nulC(-1)?.n) }
fun row79() { println(nulC(-1)?.m()) }
fun row80() { println(nulS(-1)?.length ?: eff("e")) }
fun row81() { println(nulS(-1)?.length) }
fun row82() { println(nulL(-1)?.size) }
fun row83() { println(nulL(-1)?.get(0)) }
fun row84() { println(nulM(-1)?.get("a")) }
fun row85() { println(nulF(-1)?.invoke()) }
fun row86() { println(nulL(-1).orEmpty()) }
fun row87() { println(nulS(-1).orEmpty()) }
fun row88() { println(nul(-1)?.let { it + 1 }) }
fun row89() { println(nulC(-1)?.also { println("x") }?.n) }
fun row90() { takeI(nul(-1)) }
fun row91() { show(nul(-1)) }
fun row92() { println(listOf(nul(-1), nul(1))) }
fun row93() { println(nest(-2)) }
fun row94() { println(nest(-1)) }
fun row95() { println(elv(-1)) }
fun row96() { println(nul(-1) ?: eff("d")) }
fun row97() { println(nulC(-1)?.n ?: 2) }
fun row98() { println(nulT(-1, 3) == null) }
fun row99() { println(nulT(-1, "a") ?: "b") }
fun row100() { println(nulT(-1, C(1))?.n) }
fun row101() { println(nul(-1) == eff("r")) }
fun row102() { println(eff("l") == nul(-1)) }
fun row103() { println(nul(eff("a") - 5) == null) }
fun row104() { println(listOf(1).getOrNull(-1) == null) }
fun row105() { println(listOf(1).firstOrNull { false } == null) }
fun row106() { println("a".toIntOrNull() == null) }
fun row107() { println(null == null) }
fun row108() { println(null != null) }
fun row109() { println(null === null) }
fun row110() { if (null == null) println("q") }
fun row111() { println(when (null) { null -> "n" }) }
fun row112() { println(null ?: 3) }
fun row113() { println((null as String?)?.length) }
fun row114() { println((null as C?)?.n ?: 1) }
fun row115() { val a: Int? = null; val b: Int? = null; println(a == b) }
fun row116() { println(nul(-1) is Int) }
fun row117() { println(nulC(-1) as C?) }
fun row118() { println("${nul(-1)} ${nulC(-1)}") }
fun row119() { println(try { nul(-1)!! } catch (e: NullPointerException) { -1 }) }
fun row120() { println(try { nulC(-1)!!.n } catch (e: NullPointerException) { -1 }) }
fun row121() { println(try { nulS(-1)!!.length } catch (e: NullPointerException) { -1 }) }
fun row122() { println(nul(-1)?.plus(1)) }
fun row123() { val v = nulC(-1); println(v?.n) }
fun row124() { val v = nulS(-1) ?: return; println(v) }
fun row125() { if (nulC(-1) is C) println("is") else println("not") }
fun row126() { println(requireNotNull(nul(1))) }
fun row127() { for (i in 0 until 2) { println(nul(-1) == null && i == 0) } }
fun row128() { println(nul(-1) == null || eff("o") == 1) }
fun row129() { println(nulC(-1) == null && eff("n") == 1) }
fun row130() { println(maxOf(nul(-1) ?: 0, 2)) }
fun row131() { println(nul(-1)?.compareTo(1)) }
fun row132() { println((nul(-1) ?: nul(-1)) == null) }
fun row133() { println(nulS(-1)?.get(0) == null) }
fun row134() { val p = nul(-1) to nulC(-1); println(p) }
fun row135() { println(arrayOf(nul(-1)).size) }
fun row136() { println(mutableListOf<Int?>().apply { add(nul(-1)) }) }
fun row137() { println(nulA(-1) == 3) }
fun row138() { println(nulA(-1) is String) }
fun row139() { println(id<Int?>(null) == null) }
fun row140() { println(id<C?>(null) == null) }
fun row141() { println(id<List<Int>?>(null) == null) }
fun row142() { println(id<(() -> Int)?>(null) == null) }
fun row143() { println((null as List<Int>?) == null) }
fun row144() { println((null as (() -> Int)?) == null) }
fun mk(): String = "a"
fun plain() {
    val s: String = mk()
    println(s == null)
    println(mk() != null)
    val f = { 1 }
    println(f == null)
    println(null == null)
    println((null as C?) === null)
}
fun effects() {
    if (e() == null) println("a") else println("b")
    println(e2(-1) == null)
    println(e() ?: 3)
    println(eC()?.n)
    println(e() == e2(-1))
    println(eC() === null && eff("x") == 1)
    println(e() != null || eff("y") == 1)
    val x = e(); println(x == null)
    println(when (e()) { null -> eff("w"); else -> 2 })
    while (e() != null) println("never")
    if (e2(-1) != null) println("never2")
    println(eff("z") == e())
    println(e() == eff("v"))
    println(sEff() == none())
    println("${e()} ${eC()}")
    println(isA<Int?>(null)); println(isA<Int>(e()))
    println(chk(null)); println(chk2(null)); println(chk(e())); println(g(null, null)); println(g(null, 1)); println(g(e(), eff("g")))
    println(w(-1) == null); println(w(0)); println(w(1) != null)
    println(none() == null); println(none() ?: "n")
    if (null == null) println("q") else println("r")
    println((null as C?) === null)
    val s = eff("k").let { if (it > 0) null else it }
    println(s == null)
}
fun main() {
    plain()
    effects()
    holders()
    row0()
    row1()
    row2()
    row3()
    row4()
    row5()
    row6()
    row7()
    row8()
    row9()
    row10()
    row11()
    row12()
    row13()
    row14()
    row15()
    row16()
    row17()
    row18()
    row19()
    row20()
    row21()
    row22()
    row23()
    row24()
    row25()
    row26()
    row27()
    row28()
    row29()
    row30()
    row31()
    row32()
    row33()
    row34()
    row35()
    row36()
    row37()
    row38()
    row39()
    row40()
    row41()
    row42()
    row43()
    row44()
    row45()
    row46()
    row47()
    row48()
    row49()
    row50()
    row51()
    row52()
    row53()
    row54()
    row55()
    row56()
    row57()
    row58()
    row59()
    row60()
    row61()
    row62()
    row63()
    row64()
    row65()
    row66()
    row67()
    row68()
    row69()
    row70()
    row71()
    row72()
    row73()
    row74()
    row75()
    row76()
    row77()
    row78()
    row79()
    row80()
    row81()
    row82()
    row83()
    row84()
    row85()
    row86()
    row87()
    row88()
    row89()
    row90()
    row91()
    row92()
    row93()
    row94()
    row95()
    row96()
    row97()
    row98()
    row99()
    row100()
    row101()
    row102()
    row103()
    row104()
    row105()
    row106()
    row107()
    row108()
    row109()
    row110()
    row111()
    row112()
    row113()
    row114()
    row115()
    row116()
    row117()
    row118()
    row119()
    row120()
    row121()
    row122()
    row123()
    row124()
    row125()
    row126()
    row127()
    row128()
    row129()
    row130()
    row131()
    row132()
    row133()
    row134()
    row135()
    row136()
    row137()
    row138()
    row139()
    row140()
    row141()
    row142()
    row143()
    row144()
}
