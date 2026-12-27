// P-675 (Q1424): a companion that is a value of its interface starts where Kotlin reads it: the trigger of its initialiser stands in front of the statement.
interface Named {
    val name: String
    fun greet() = "hi $name"
}

fun log(s: String): String { println(s); return s }

class H {
    companion object : Named {
        init { println("H") }
        override val name = "h"
        val count = 2
    }
}

class I { companion object : Named { override val name = log("I") } }
class J { companion object : Named { init { println("J") }; override val name = "j" } }
class K { companion object : Named { init { println("K") }; override val name = "k" } }
class L { companion object : Named { init { println("L") }; override val name = "l" } }
class M { companion object : Named { init { println("M") }; override val name = "m" } }
class N { companion object : Named { init { println("N") }; override val name = "n" } }
class O { companion object : Named { init { println("O") }; override val name = "o" } }
class P { companion object : Named { init { println("P") }; override val name = "p" } }
class Quiet { companion object : Named { override val name = "quiet" } }
class R { companion object : Named { init { println("R") }; override val name = "r" } }
class A { companion object : Named { init { println("A") }; override val name = "a" } }
class B { companion object : Named { init { println("B") }; override val name = "b" } }
class D { companion object : Named { init { println("D") }; override val name = "d" } }
class E { companion object : Named { init { println("E") }; override val name = "e" } }
class F { companion object : Named { init { println("F") }; override val name = "f" } }
class G { companion object : Named { init { println("G") }; override val name = "g" } }
class S { companion object : Named { init { println("S") }; override val name = "s" } }

class Holder { val n: Named = E }
object Reg { val n: Named = F }

fun take(x: Named) { println("take ${x.name}") }
fun two(a: String, x: Named) { println("two $a ${x.name}") }
fun va(vararg x: Named) { println("va ${x.size}") }
inline fun iva(vararg x: Named) { println("iva ${x.size}") }
fun give(): Named { println("give"); return J }
fun Named.show() { println("show $name") }
fun dflt(x: Named = K) { println("dflt ${x.name}") }

val top: Named = R

fun nothing(): Named? { println("nothing"); return null }
fun pick(b: Boolean): Named = if (b) A else B
fun each(f: () -> Unit) { println("each"); f(); f() }
fun take2(x: Named): Boolean { println("take2 ${x.name}"); return true }

fun main() {
    println("main")
    two(log("first"), H)
    take(H)
    va(I)
    val v: Named = L
    println("after ${v.name}")
    println(give().name)
    val list = listOf<Named>(log("before").let { M }, M)
    println(list.size)
    N.show()
    println(O.greet())
    dflt()
    println("x")
    iva(P, P)
    take(Quiet)
    va(Quiet, Quiet)
    println(top.name)
    println(H.name)
    println(H.count)
    println(pick(false).name)
    println(pick(true).name)
    val d = nothing() ?: D
    println(d.name)
    println(Holder().n.name)
    println(Reg.n.name)
    each { take(G) }
    var i = 0
    while (i < 2 && take2(S)) i++
    println(give() == J)
}
