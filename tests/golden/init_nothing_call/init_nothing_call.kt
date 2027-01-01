// P-875: a call of a function that never returns as an initialiser and as the body of a function
fun stop(): Nothing = throw IllegalStateException("stop")
class A { companion object { val z: Int = stop(); val y = 2 } }
class B { companion object { val z: Nothing = stop() } }
class D { companion object { val y = 1; val z: String = stop() } }
fun f(): Int = stop()
fun g(): Int { return stop() }
fun h(): Int = throw IllegalStateException("s")
class E1 { val z: Int = stop() }
object Ob { val z: String = stop() }
fun t(n: String, f: () -> Any?) {
    for (i in 1..2) try { println("$n ${f()}") } catch (e: Throwable) { println("$n $i ${kind(e)}") }
}
fun main() { println("start"); t("A") { A.z }; t("A") { A.y }; t("D") { D.z }; t("D") { D.y }; t("B") { B() }
    t("f") { f() }; t("g") { g() }; t("h") { h() }; t("E1") { E1().z }; t("Ob") { Ob.z } }
fun kind(e: Throwable): String = when (e) { is ExceptionInInitializerError -> "EIIE"; is NoClassDefFoundError -> "NCDF"; is NotImplementedError -> "NIE"; else -> "other ${e.message}" }
