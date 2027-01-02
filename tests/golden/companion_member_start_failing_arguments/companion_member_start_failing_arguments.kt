// P-887: an argument may fail in a function, a constructor or a `toString` that it calls: the class has started then
class F1 { companion object { init { println("F1") }; fun g(n: Int) = n } }
class F2 { companion object { init { println("F2") }; fun g(n: Int) = n } }
class F3 { companion object { init { println("F3") }; fun g(n: Int) = n } }
class F4 { companion object { init { println("F4") }; fun g(n: Any) = n } }
class F5 { companion object { init { println("F5") }; fun g(n: String) = n } }
class F7 { companion object { init { println("F7") }; fun g(n: Int) = n } }
class F8 { companion object { init { println("F8") }; fun g(n: Int) = n } }
fun parse(s: String) = s.toInt()
class Pa(val s: String) { fun parse() = s.toInt(); override fun toString() = "P" + s.toInt() }
class Ini(s: String) { val n = s.toInt() }
open class Op { open fun v() = 1 }
class Op2 : Op() { override fun v(): Int = throw IllegalStateException("v") }
fun t(f: () -> Any?) { try { println(f()) } catch (e: Exception) { println(e is NumberFormatException) } }
class Iter : Iterable<Int> { override fun iterator(): Iterator<Int> { println("iter"); return listOf(1).iterator() } }
fun main() {
    t { F1.g(parse("x")) }; t { F2.g(Pa("x").parse()) }; t { F3.g(Ini("x").n) }; t { F4.g(Ini("x")) }; t { F5.g("a${Pa("x")}") }
    val o: Op = Op2(); t { F7.g(o.v()) }
    t { F8.g(Iter().map { it + 1 }.size) }
}
