object Late { init { println("Late") }; var n = 0; fun add() { n++ } }
object A { init { println("A") } }
object B { init { println("B") } }
object Recv { init { println("Recv") }; var v = 1; inline fun twice(x: Int) = v + x + v }
interface Cmp { fun cmp(o: Int): Int }
class H { companion object : Cmp { init { println("H") }; override fun cmp(o: Int) = o } }
object V { init { println("V") } }
object Plain { const val c = 1 }
fun id(i: Int): Int { println("id $i"); return i }
inline fun early(skip: Boolean, c: Any): Int { if (skip) return 0; println("body"); println(c === Late); return 1 }
inline fun order(x: Int, a: A, y: Int, b: B): Int { println("in"); println(b === B); println(a === A); return x + y }
inline fun cmp(skip: Boolean, c: Cmp) { if (!skip) println(c.cmp(4)) }
inline fun va(skip: Boolean, vararg x: Any) { println("va"); if (!skip) println(x.size) }
inline fun lam(c: Any, f: (Any) -> Unit) { println("lam"); f(c) }
inline fun p(c: Plain) = c === Plain
// a companion with an initialiser has no Go type: it is started at the call and stands at each read
interface Named { val name: String; fun hello() = "hello $name" }
class Ck { companion object { init { println("Ck") }; val k = 3; var n = 0; fun g() = k * 2 } }
class Ce { companion object { val list = mutableListOf(1); fun add(i: Int) { list += i } } }
class Ih { companion object : Named { init { println("Ih") }; override val name = "h" } }
class Ii { companion object : Named { init { println("Ii") }; override val name = "i" } }
class Cj { companion object { init { println("Cj") } } }
class Cl { companion object { init { println("Cl") }; const val c = 7 } }
class Cm { companion object { init { println("Cm") }; fun f() = 1 } }
inline fun peek(skip: Boolean, o: Any?): Int { if (skip) return 0; println("body"); return 1 }
inline fun <T : Named> named(skip: Boolean, o: T) { println("named"); if (!skip) println(o.hello()) }
inline fun sum(a: Int, o: Any, b: Int) = a + b
inline fun Ck.Companion.twice() = k + g()

fun companions() {
    println(with(Ck) { println("in"); k })
    println(Ck.run { g() })
    Ce.apply { add(2) }
    println(Ce.list)
    println(with(Ce) { list.size })
    println(peek(true, Cm))
    named(true, Ih)
    named(false, Ii)
    println(sum(id(1), Cj, id(2)))
    println(with(Cl) { println("in"); c })
    println(Ck.twice())
    with(Ck) { n = 4; n++; println(n) }
}

fun main() {
    println(early(true, Late))
    println(early(false, Late))
    println(order(id(1), A, id(2), B))
    println(Recv.twice(id(3)))
    cmp(true, H)
    cmp(false, H)
    va(true, id(4), V)
    lam(Late) { println(it === Late) }
    with(Late) { add(); add(); println(n) }
    Late.apply { add() }.also { println(it.n) }
    println(p(Plain))
    companions()
}
