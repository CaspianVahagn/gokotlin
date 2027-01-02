// P-887: where the call stands: initialisers, `super(..)`, defaults, lambdas, conditions, loops, and code of the class, which has started
fun log(s: String): Int { println(s); return s.length }
fun boom(s: String): Int = throw IllegalStateException(s)

val top = Top.g(log("top"))
class Top { companion object { init { println("Top") }; fun g(n: Int) = n } }
class InField { companion object { init { println("InField") }; fun g(n: Int) = n } }
class Holder { val f = InField.g(log("field")); val x: Int; init { x = InField.g(log("init")) } }
class InSuper { companion object { init { println("InSuper") }; fun g(n: Int) = n } }
open class Parent(val n: Int)
class Child : Parent(InSuper.g(log("super argument")))
class InDefault { companion object { init { println("InDefault") }; fun g(n: Int) = n } }
fun def(n: Int = InDefault.g(log("default"))) = n
class InLambda { companion object { init { println("InLambda") }; fun g(n: Int) = n } }
class InWhile { companion object { init { println("InWhile") }; fun g(n: Int) = n } }
class InWhen { companion object { init { println("InWhen") }; fun g(n: Int) = n } }
class InAnd { companion object { init { println("InAnd") }; fun g(n: Int) = n } }
class Yes { companion object { init { println("Yes") }; fun g(n: Int) = n } }
class No { companion object { init { println("No") }; fun g(n: Int) = n } }
class InInline { companion object { init { println("InInline") }; fun g(n: Int) = n } }
inline fun use(a: Int, f: (Int) -> Int) = f(a) + InInline.g(log("in inline"))
class Discarded { companion object { init { println("Discarded") }; fun g(n: Int) = n } }
open class Base { companion object { init { println("Base") }; fun g(n: Int) = n } }
class Sub : Base() { fun inherited() = g(log("in sub")) }
class Member {
    companion object { init { println("Member") }; fun g(n: Int) = n; fun self() = g(log("self")) }
    fun own() = g(log("own")) + listOf(1).sumOf { g(log("lambda")) }
    fun objects(): Int { val o = object { fun r() = Member.g(log("object")) }; class Local { fun r() = Member.g(log("local")) }; return o.r() + Local().r() }
}
interface Face {
    fun own(): Int = g(log("own default"))
    companion object { init { println("Face") }; fun g(n: Int) = n }
}

fun branch(b: Boolean) = if (b) Yes.g(log("yes")) else No.g(log("no"))

fun main() {
    println("-- top"); println(top)
    println("-- field"); println(Holder().f)
    println("-- super"); println(Child().n)
    println("-- default"); println(def())
    println("-- lambda"); val l = { InLambda.g(log("lambda")) }; println("made"); println(l()); println(listOf(1, 2).map { InLambda.g(log("m$it")) })
    println("-- loops"); var i = 0; while (InWhile.g(log("w$i")) + i < 4) i++; do { i-- } while (InWhile.g(log("d$i")) + i > 2); println(i)
    println("-- when"); when (InWhen.g(log("sub"))) { 1 -> println("one"); InWhen.g(log("two")) -> println("x"); else -> println("else") }
    println("-- and"); if (i > 100 && InAnd.g(log("never")) > 1) println("x"); println(i < 100 && InAnd.g(log("yes")) > 1)
    println("-- branch"); println(branch(true)); println(branch(false))
    println("-- inline"); println(use(log("use")) { it + log("lam") })
    println("-- discarded"); Discarded.g(log("a"))
    println("-- subclass"); println(Sub().inherited())
    println("-- member"); println(Member.self()); println(Member().own()); println(Member().objects())
}
