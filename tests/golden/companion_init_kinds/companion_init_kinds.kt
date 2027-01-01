// P-875: throwing initialisers in the companion of an interface, an enum and a class with a supertype, beside `init` blocks, `Unit` values, `var`s, and in an object
fun boom(s: String): Nothing = throw IllegalStateException(s)
interface Sh { fun area(): Int; fun d() = "d" + area() }
interface Mod { fun f() = 1; companion object { val bad: Int = error("iface"); val ok = 2 } }
enum class En { A, B; companion object { val m = entries.associateBy { it.name }.getValue("C") ; fun of() = m } }
class Im(val q: Int) { companion object : Sh { val k: Int = "zz".length / (q0 - 1); override fun area() = k } }
const val q0 = 1
class Or(val n: Int) {
    fun inst() = n
    companion object {
        val a = mutableListOf(1)
        init { println("init 1") }
        val b: Int = checkNotNull(a.getOrNull(3)) { "b" }
        init { println("init 2") }
        val c = 5
        fun f() = c
    }
}
class Nv { companion object { val z: Nothing = boom("nv"); val y = 1 } }
class Nl { companion object { val z: String? = boom("nl"); lateinit var l: String } }
class Vs { companion object { var v: Int = "1x".toInt() } }
class Good { companion object { var v: Int = "41".toInt(); val lz = v + 1; val u = println("u"); var w: String = listOf("q").first(); fun up() { v++; w += "!" } } }
open class Base { companion object { val b: Int = listOf(1)[0]; init { println("base") } } }
object Ob { val x: Int = listOf(1, 2)[2]; val y = println("no") }
object Op { val x: Int = boom("op"); init { println("never") } }
class Pr { private companion object { private val t = IntArray(3); private val k: Int = t[3] }; fun g() = k }
class TC { companion object { val x = try { error("in") } catch (e: IllegalStateException) { "caught" }; val n: Int? = "q".toIntOrNull(); val w = run { if (n == null) return@run 3; 4 } } }
fun t(name: String, f: () -> Any?) { for (i in 1..2) try { println("$name ${f()}") } catch (e: Throwable) { println("$name ${when (e) { is ExceptionInInitializerError -> "EIIE ${(e.cause!!.message ?: "-").substringBefore(' ')} ${e.message}"; is NoClassDefFoundError -> "NCDF " + e.message; else -> "?? " + e.message }}") } }
fun main() {
    println("start")
    t("Mod") { Mod.ok }; t("En") { En.of() }; t("Im") { Im.area() }; t("ImV") { val s: Sh = Im; s.d() }
    t("Or") { Or(1).inst() }; t("OrF") { Or.f() }; t("Nv") { Nv.y }; t("Nl") { Nl.l }; t("Vs") { Vs.v = 3; Vs.v }
    println(Good.v); Good.up(); println(Good.lz); println(Good.w); Good.v = 9; println(Good.lz + Good.v)
    t("Base") { Base.b }; t("Ob") { Ob.y }; t("Op") { Op.x }; t("Pr") { Pr().g() }
    println(TC.x); println(TC.n); println(TC.w)
}
