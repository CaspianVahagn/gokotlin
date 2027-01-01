// P-880: every use of a companion that starts its class starts the superclass too: as a value, an inherited default member, an inlined function, a statement, a reference, in a template
fun log(s: String): Int { println(s); return s.length }
interface Shape { fun area(): Int; fun twice() = area() * 2 }
open class Base { companion object { init { println("base") } } }
class Sub : Base() { companion object : Shape { override fun area() = 4 } }
open class Base2 { companion object { init { println("base2") } } }
class Sub2 : Base2() { companion object : Shape { override fun area() = 5; val k = 1 } }
open class Base3 { companion object { init { println("base3") } } }
class Sub3 : Base3() { companion object { inline fun each(f: (Int) -> Unit) { f(1); f(2) } } }
open class Base4 { companion object { init { println("base4") } } }
class Sub4 : Base4() { companion object }
open class Base5 { companion object { init { println("base5") } } }
class Sub5 : Base5() { companion object { fun mk(n: Int) = n + 1; val t = 3 } }
open class Base6 { companion object { init { println("base6") } } }
class Sub6 : Base6() { companion object { var n = 1; val s: String = "a" } }
// the arguments of the superclass run after the start of the superclass; one without an effect needs no start of its own
open class ArgBase(val n: Int) { companion object { var made = 0; init { println("argBase") } }; init { made++ } }
class Reads : ArgBase(made)
class Fails(s: String) : ArgBase(s.toInt())
class Plain(a: Int, b: Int) : ArgBase(a + b)
open class AppError(m: String) : Exception(m) { companion object { val t = log("appError") } }
class NotFound(k: String) : AppError("no " + k) { companion object { val codes = listOf(404) } }
// a superclass whose companion runs nothing: everything stays as it is
open class Quiet { companion object { val xs = listOf(1); const val K = 2 } }
class QuietSub : Quiet() { companion object { val ys = listOf(3) } }
open class Base7 { companion object { init { println("base7") } } }
fun local() {
    open class L : Base7()
    val o = object : Base7() { override fun toString() = "o" }
    println("$o ${(L() as Any) is Base7}")
}
fun take(s: Shape) = println("take ${s.area()}")
fun main() {
    println("-- value"); take(Sub)
    println("-- default"); println(Sub2.twice())
    println("-- inline"); Sub3.each { println(it) }
    println("-- statement"); Sub4; println("end")
    println("-- ref"); val f = Sub5::mk; println("made"); println(f(1))
    println("-- order"); println("${log("x")} ${Sub6.n} ${log("yy")}"); Sub6.n += 2; println(Sub6.n)
    println("-- arguments"); println(Reads().n); println(Plain(1, 2).n); try { Fails("x") } catch (e: NumberFormatException) { println("nfe") }
    println("-- exception"); println(NotFound.codes); try { throw NotFound("k") } catch (e: AppError) { println(e.message) }
    println("-- quiet"); println(QuietSub.ys + Quiet.xs); QuietSub()
    println("-- local"); local()
}
