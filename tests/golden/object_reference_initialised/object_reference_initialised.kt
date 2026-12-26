// A reference to a member of an object, and an object passed to an inline function, initialise it there, also when only a property initialiser or a superclass runs code
// (P-661 with P-671: the rule for an object that does nothing is asked before the initialisers are in the constructor). The output is that of JVM Kotlin.
fun say(s: String): Int { println(s); return s.length }
open class Base(val t: String) { val b = say("Base $t"); fun h(x: Int) = x + b }
object S : Base("S")
open class Quiet { val q = 3; fun h(x: Int) = x + q }
object T : Quiet()
object L { val z by lazy { say("lazy") }; fun g(x: Int) = x + z }
object V { val list = mutableListOf(say("V")); fun g(x: Int) = x + list.size }
inline fun early(skip: Boolean, o: Any): Int { if (skip) return 0; println("body"); return 1 }
fun main() {
    val a = S::h; println("a"); println(a(1)); val t = T::h; println(t(1)); val l = L::g; println("l"); println(l(1)); println(l(2)); val v = V::g; println("v"); println(v(1))
    println(early(true, S)); println(early(false, T))
}
