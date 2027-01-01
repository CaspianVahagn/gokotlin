// P-875: a companion whose initialiser throws starts at the first use of its class, as on the JVM: an `ExceptionInInitializerError`, then `NoClassDefFoundError`s
class A1 { companion object { val z: Int = error("no") } }
class A2 { companion object { val z: Int = "x".toInt() } }
class A3 { companion object { val z: Int = listOf(1)[3] } }
class A4 { companion object { val k = 0; val z: Int = 1 / k } }
class A5 { companion object { val s: String? = null; val z: String = s!! } }
class A6 { companion object { val z: Int = throw IllegalStateException("t") } }
class A7 { companion object { val z: Int = run { check("a".length > 2) { "chk" }; 1 } } }
class A8 { companion object { val z: String = requireNotNull(null as String?) { "rq" } } }
class A9 { companion object { val m = mapOf("a" to 1); val z = m.getValue("b") } }
class B1 { companion object { val z = emptyList<Int>().first() } }
class B2 { companion object { val a: Any = "s"; val z = a as Int } }
class B3 { companion object { val z: Int = intArrayOf(1)[2] } }
class B4 { companion object { val z = Regex("(") } }
class B5 { companion object { val z = TODO("later") as Int } }
class B6 { companion object { val t = "abc"; val z = t.substring(t.length + 2) } }
class B7 { companion object { val z = listOf(1, 2).map { if (it > 1) throw IllegalStateException("m") else it } } }
class B8 { companion object { val z = buildString { append("x"); error("bs") } } }
class B9 { companion object { val z = listOf(1, 2).single() } }
class C1 { companion object { var z: Int = error("no") ; fun f() = 1 } }
class C2 { companion object { val z = List(2) { it / (it - 1) } } }
fun t(n: String, f: () -> Any?) {
    for (i in 1..2) try { println("$n ${f()}") } catch (e: Throwable) { println("$n $i ${kind(e)} ${e is NoClassDefFoundError || e.cause != null}") }
}
fun main() {
    println("start")
    t("A1") { A1.z }; t("A2") { A2.z }; t("A3") { A3.z }; t("A4") { A4.z }; t("A5") { A5.z }; t("A6") { A6.z }; t("A7") { A7.z }; t("A8") { A8.z }; t("A9") { A9.z }
    t("B1") { B1.z }; t("B2") { B2.z }; t("B3") { B3.z }; t("B4") { B4.z }; t("B5") { B5.z }; t("B6") { B6.z }; t("B7") { B7.z }; t("B8") { B8.z }; t("B9") { B9.z }
    t("C1") { C1.f() }; t("C1n") { C1() }; t("C2") { C2.z }
}
fun kind(e: Throwable): String = when (e) { is ExceptionInInitializerError -> "EIIE"; is NoClassDefFoundError -> "NCDF"; is NotImplementedError -> "NIE"; else -> "other $e" }
