// P-875: properties of the type `Unit`: the initialiser runs where it stands, the value is `kotlin.Unit`
fun stop(): Nothing = throw IllegalStateException("stop")
object O { val b = println("x"); val c = 3 }
object O2 { init { println("i") }; val u: Unit = Unit; var w = println("w") }
class K { val b = println("k"); var c = Unit }
class CC { companion object { val b = println("cc"); val n = 4; var q = Unit } }
val top = println("top")
data class DU(val u: Unit, val n: Int)
class Plain(val u: Unit, val n: Int)
fun second(u: Unit, n: Int) = n
class Box<T>(val t: T, var u: T)
fun same(u: Unit): Unit = u
interface I { val u: Unit }
class A : I { override val u get() = println("g") }
open class Op { open val u: Unit get() = println("op") }
fun main0() {
    println("start")
    println(O.c); println(O.b); println(O2.u); println(O2.w); O2.w = println("again"); println(O2.w)
    val k = K(); println(k.b); println(k.c); k.c = k.b; println(k.b == k.c)
    println(CC.n); println(CC.b); CC.q = Unit; println("${CC.q}")
    println(top)
    println(DU(Unit, 1))
}
fun main1() {
    println(Plain(Unit, 1).n); println(second(println("x"), 2))
}
fun main2() {
    val b = Box(println("a"), Unit); println(b.t); b.u = println("c"); println(b.u == b.t)
}
fun main3() {
    val i: I = A(); println(i.u); Op().u
}
fun main() { main0(); main1(); main2(); main3() }
