// P-884: the first instance of a class starts it, so a read in front of it or among its arguments is ordered against what the start writes
var counter = 0
val seen = mutableListOf<String>()
fun show(a: Any?, b: Any?) = println("$a $b $counter")
fun tick(): Int { counter++; return counter }
class C1(val n: Int) { companion object { init { counter++ } } }
class C2(val n: Int) { companion object { init { counter++ } } }
class C3(val n: Int) { companion object { init { counter++ } } }
class C4(val n: Int) { companion object { init { counter++; seen += "C4" } } ; override fun toString() = "C4($n)" }
class C5(val n: Int) { companion object { init { counter++; seen += "C5" } } }
open class B6 { companion object { init { counter += 10 } } }
class C6(val n: Int) : B6()
class C7(val n: Int) { companion object { init { counter++ } } }
class C8(val n: Int) { companion object { init { counter++ } } }
class C9(val n: Int) { companion object { val at = counter } }
class C10(val n: Int) { companion object { init { counter++ } } }
class C11(val n: Int) { companion object { val self = C11(5); init { counter++ } } }
class C12(val n: Int) { companion object { init { counter++ } } }
class C13(val n: Int) { companion object { init { counter++ } } }
fun make(n: Int) = C10(n).n
class Box(var v: Int)
val box = Box(1)
class C14(val n: Int) { companion object { init { box.v = 7 } } }
// what nobody can see keeps its Go: pure arguments, a start that only makes values, a read beside a start that only prints
fun log(s: String): Int { println(s); return s.length }
fun sq(n: Int) = n * n
class Own(val n: Int, val s: String = "") { companion object { init { println("Own") } } }
class Silent(val n: Int) { companion object { val made = mk(3); private fun mk(n: Int) = Silent(n) } }
class Parse(val n: Int) { companion object { val k = "12".toInt() } }
class Table(val n: Int) { companion object { private val squares = List(4) { sq(it) }; fun of(i: Int) = squares[i] } }
fun unseen(a: Int, xs: List<Int>) {
    println(Own(a, "x$a").n + Own(sq(a)).n + Own(listOf(a, a).size).n + Own(xs.map { it + 1 }.size).n)
    println(Silent(log("silent")).n + Silent(a).n)
    println(Parse(a).n + Table(xs.size).n + counter + Table(a).n + Table.of(2))
    val o = Own(a)
    println(Own(o.n, o.s).n)
}

fun main() {
    unseen(3, listOf(1, 2))
    show(counter, C1(1).n)
    println("$counter ${C2(1).n} $counter")
    println(listOf(counter, C3(1).n, counter))
    println("$seen ${C4(1)} $seen")
    println(counter + C5(1).n * 100)
    show(counter, C6(1).n)
    val before = counter; val c = C7(counter); println("$before ${c.n}")
    val x = counter; val y = C8(2); println("$x ${y.n} $counter")
    C9(tick()); println(C9.at)
    show(counter, make(3))
    show(counter, C11(1).n)
    println(mapOf(counter to C12(1).n))
    val arr = intArrayOf(counter, C13(0).n, counter); println(arr.toList())
    show(box.v, C14(box.v).n)
}
