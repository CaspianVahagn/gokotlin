// P-862: an initialiser that always throws, in objects, classes and constructors: nothing of the constructor follows the panic
fun stop(): Nothing = throw IllegalStateException("stop")
fun t(s: String, f: () -> Unit) { try { f(); println("$s ok") } catch (e: Throwable) { println("$s caught") } }
object O { val q: Int = throw IllegalStateException("no") }
object O2 { val a = 1; val q: Int = throw IllegalStateException("no"); val b = side("never") }
object O3 { val q: Int = stop(); val b = 2 }
object O4 { init { throw IllegalStateException("no") } }
object O5 { val q: Int = error("no"); fun f() = q }
object O6 { val q: String = null ?: throw IllegalStateException("no"); init { println("never") } }
class C1 { val q: Int = throw IllegalStateException("no") }
class C2(val x: Int) { val q: Int = throw IllegalStateException("no"); val r = x + 1 }
class C3 { init { println("in"); throw IllegalStateException("no") } }
class C4(val x: Int) { init { if (x > 1) throw IllegalStateException("no") }; val y = x }
class C5(val x: Int) { constructor() : this(1) { throw IllegalStateException("no") } }
fun side(s: String): Int { println(s); return 1 }
open class B1 { init { throw IllegalStateException("no") } }
class D1 : B1() { val w = 1 }
class D2(n: Int) : B2(n, error("arg"))
open class B2(val n: Int, val m: Int)
enum class E(val n: Int) { A(1) }
class C8 { val q: Int by lazy { throw IllegalStateException("no") } }
interface R { fun r(): Int }
fun mk() = object : R { val q: Int = throw IllegalStateException("no"); override fun r() = q }
data class DC(val a: Int) { init { while (true) { if (a > 0) throw IllegalStateException("no") } } }
class C9 { val a: Int = run { throw IllegalStateException("no") } }
class C10(a: Any) { val s: String = a as? String ?: throw IllegalStateException("no") }
fun main() {
    t("O") { println(O.q) }; t("O2") { println(O2.q) }; t("O3") { println(O3.b) }; t("O4") { println(O4) }; t("O5") { println(O5.f()) }; t("O6") { println(O6.q) }
    t("C1") { println(C1().q) }; t("C2") { println(C2(1).r) }; t("C3") { C3() }; t("C4") { println(C4(1).y); C4(2) }
    t("C5") { println(C5(2).x); C5() };
    t("D1") { println(D1().w) }; t("D2") { D2(1) }; t("E") { println(E.A.n) }; t("C8") { println(C8().q) }; t("mk") { println(mk().r()) }
    t("DC") { println(DC(1)) }; t("C9") { println(C9().a) }; t("C10") { println(C10("s").s); C10(1) }
}
