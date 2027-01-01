// P-880: the companion of a superclass throws: the first use of the subclass has the exception as cause, and both classes cannot be used any more
fun log(s: String): Int { println(s); return s.length }
fun show(label: String, f: () -> Unit) {
    try { f(); println("$label ok") }
    catch (e: ExceptionInInitializerError) { println("$label ExceptionInInitializerError ${e.message} / ${e.cause?.message}") }
    catch (e: NoClassDefFoundError) { println("$label NoClassDefFoundError ${e.message}") }
    catch (e: NotImplementedError) { println("$label ${e.message}") }
}
open class B1 { companion object { val x: Int = error("b1") } }
class S1 : B1() { companion object { val y = log("s1") } }
open class B2 { companion object { init { println("b2"); throw IllegalStateException("b2") } } }
class S2 : B2() { companion object { val xs = listOf(1) } }
class S2b : B2() { companion object { val y = log("s2b"); fun f() = 1 } }
open class B3 { companion object { val x: Int = error("b3") } }
class S3 : B3()
open class B4 { companion object { val x: Int = error("b4") } }
object O4 : B4() { fun f() = println("O4.f") }
open class B5 { companion object { val x: Int = TODO("b5") } }
class S5 : B5() { companion object { val y = log("s5") } }
open class B6 { companion object { val b = log("b6") } }
open class M6 : B6() { companion object { val m: Int = error("m6") } }
class S6 : M6() { companion object { val s = log("s6") } }
fun main() {
    show("S1") { S1() }; show("S1") { S1() }; show("S1.y") { println(S1.y) }; show("B1") { B1() }; show("B1.x") { println(B1.x) }
    show("S2.xs") { println(S2.xs) }; show("S2.xs") { println(S2.xs) }; show("S2b.f") { S2b.f() }; show("S2b.f") { S2b.f() }; show("B2") { B2() }
    show("B3") { B3() }; show("S3") { S3() }
    show("O4") { O4.f() }; show("O4") { O4.f() }; show("B4") { B4() }
    show("S5") { S5() }; show("S5") { S5() }; show("B5") { B5.x }
    show("S6") { S6.s }; show("S6") { S6.s }; show("M6") { M6.m }; show("B6") { println(B6.b) }
}
