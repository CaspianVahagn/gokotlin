// P-887: a call of a companion function starts the class before the arguments are evaluated, whatever they hold
import kotlin.jvm.JvmStatic

fun log(s: String): Int { println(s); return s.length }
fun boom(s: String): Int = throw IllegalStateException(s)

class Call { companion object { init { println("Call") }; fun g(n: Int) = n; fun h(n: Int) = n + 1 } }
class Default { companion object { init { println("Default") }; fun g(a: Int = log("default a"), b: Int = log("default bb")) = a * 10 + b } }
class Default2 { companion object { init { println("Default2") }; fun g(a: Int = log("default a"), b: Int = log("default bb")) = a * 10 + b } }
class Vararg { companion object { init { println("Vararg") }; fun g(vararg n: Int) = n.size } }
class Lambda { companion object { init { println("Lambda") }; fun g(a: Int, f: (Int) -> Int) = f(a) } }
class Static { companion object { init { println("Static") }; @JvmStatic fun g(n: Int) = n } }
class Generic<T>(val t: T) { companion object { init { println("Generic") }; fun <U> g(n: U) = n } }
class Tail { companion object { init { println("Tail") }; tailrec fun g(n: Int, k: Int): Int = if (n == 0) k else g(n - 1, k + log("rec")) } }
class Named { companion object Factory { init { println("Named") }; fun g(n: Int) = n } }
class Get { companion object { init { println("Get") }; operator fun get(n: Int) = n } }
class Set { companion object { init { println("Set") }; operator fun set(n: Int, m: Int) { println("set $n $m") } } }
class Invoke { companion object { init { println("Invoke") }; operator fun invoke(n: Int) = n } }
class Plus { companion object { init { println("Plus") }; operator fun plus(n: Int) = n } }
class Contains { companion object { init { println("Contains") }; operator fun contains(n: Int) = n > 3 } }
class Infix { companion object { init { println("Infix") }; infix fun foo(n: Int) = n } }
class Inlined { companion object { init { println("Inlined") }; inline fun f(n: Int, b: (Int) -> Int) = b(n) + log("body") } }
class Ref { companion object { init { println("Ref") }; fun g(n: Int) = n } }
class Ref2 { companion object { init { println("Ref2") }; fun g(n: Int) = n } }
class Jump { companion object { init { println("Jump") }; fun g(n: Int) = n } }
class Caught { companion object { init { println("Caught") }; fun g(n: Int) = n } }
class Mapped { companion object { init { println("Mapped") }; fun g(xs: List<Int>) = xs.sum() } }
class Chain { companion object { init { println("Chain") }; fun make(n: Int): Chain? = if (n > 0) Chain() else null }; fun then(n: Int) = n }
class Maker(val n: Int) { companion object { init { println("Maker") }; fun of(n: Int) = Maker(n) } }
class Counted { companion object { val d = counter + 100; init { counter += 10 }; fun g(n: Int) = n + d } }
class Counted2 { companion object { init { counter += 10 }; fun g(n: Int) = n } }
class Counted3 { companion object { init { counter += 10 }; fun g(n: Int) = n } }
interface Face { companion object { init { println("Face") }; fun g(n: Int) = n } }
interface Shape { fun area(n: Int): Int; fun twice(n: Int) = area(n) * 2 }
class Sq { companion object : Shape { init { println("Sq") }; override fun area(n: Int) = n } }
class Sq2 { companion object : Shape { init { println("Sq2") }; override fun area(n: Int) = n } }
enum class En { A, B; companion object { init { println("En") }; fun g(n: Int = log("en default")) = n } }
enum class Ent { A, B; companion object { init { println("Ent") } } }
enum class Ent2 { A, B; companion object { init { println("Ent2") } } }
class TakesEntry { companion object { init { println("TakesEntry") }; fun g(e: Ent, f: Ent2 = Ent2.B) = e.ordinal + f.ordinal } }
open class Base { companion object { init { println("Base") }; fun g(n: Int) = n } }
class Sub : Base() { companion object { init { println("Sub") }; fun h(n: Int) = n } }
var counter = 0

fun early(x: Int?): String { Jump.g(x ?: return "early"); return "late" }
fun show(a: Int, b: Int) = println("$a $b")

fun main() {
    println("-- call"); println(Call.g(Call.h(log("nested"))))
    println("-- default"); println(Default.g()); println(Default2.g(log("given")))
    println("-- vararg"); println(Vararg.g(1, log("x"), *IntArray(log("y"))))
    println("-- lambda"); println(Lambda.g(log("a")) { log("in lambda") + it })
    println("-- static"); println(Static.g(log("a")))
    println("-- generic"); println(Generic.g(log("a")))
    println("-- tailrec"); println(Tail.g(log("a"), 0))
    println("-- named"); println(Named.g(log("a")))
    println("-- operators"); println(Get[log("i")]); Set[log("i")] = log("jj"); println(Invoke(log("inv"))); println(Plus + log("plus")); println(log("in") in Contains); println(Infix foo log("foo"))
    println("-- inline"); println(Inlined.f(log("b")) { it + log("lam") })
    println("-- reference"); val r = Ref::g; println("made"); println(r(log("a"))); println(listOf(log("one")).map(Ref2::g))
    println("-- jump"); println(early(null)); println(early(1))
    println("-- try"); println(Caught.g(try { boom("x") } catch (e: IllegalStateException) { log("caught") }))
    println("-- inlined lambda"); println(Mapped.g(listOf(1, 2, 3).map { log("m$it") }.filter { it > 1 }))
    println("-- safe"); println(Chain.make(log("make"))?.then(log("then"))); println(Chain.make(log(""))?.then(log("never"))); println(log("let").let { Chain.make(it) } != null)
    println("-- factory"); println(Maker.of(Maker.of(log("inner")).n).n)
    println("-- reads"); counter = 5; println(Counted.g(counter++)); println(counter); show(counter, Counted2.g(1)); println("$counter ${Counted3.g(counter)} $counter")
    println("-- interface"); println(Face.g(log("a")))
    println("-- implements"); println(Sq.area(log("area"))); println(Sq2.twice(log("twice")))
    println("-- enum"); println(En.g())
    println("-- entry argument"); println(TakesEntry.g(Ent.B))
    println("-- superclass"); println(Sub.h(log("a")))
    println("-- before and after"); println(log("first") + Late.g(log("a"), "s${log("b")}") + log("last"))
    println("-- template"); println("a${log("first")}b${Late2.g(log("second"))}c${log("third")}")
}

class Late { companion object { init { println("Late") }; fun g(n: Int, s: String) = n } }
class Late2 { companion object { init { println("Late2") }; fun g(n: Int) = n } }
