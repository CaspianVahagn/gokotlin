// P-884: where Kotlin starts the class after the arguments: a `try`, a loop, a `break` out of them, a lambda that is inlined there; and the calls that look like it and are none
fun log(s: String): Int { println(s); return s.length }
var top = 0
fun five() = log("five")
fun plain(f: () -> Int) = f()
val later = { k: Int -> log("later$k") }
inline fun tryIn(n: Int): Int = try { n + log("body") } finally { println("f") }
inline fun letIn(n: Int): Int = n.let { it + log("body") }
inline fun noin(n: Int, noinline f: () -> Int): Int = n + f()
inline fun nested(n: Int, crossinline f: () -> Int): Int { val g = { f() }; return n + g() }
inline fun cross(n: Int, crossinline f: () -> Int): Int = n + f()
inline fun dflt(n: Int, f: () -> Int = { log("dflt") }): Int = n + f()
inline fun apply1(n: Int, f: (Int) -> Int): Int = f(n)
inline fun make(f: () -> Int): Int = Made(f()).n
inline fun make2(f: () -> Int): Int = make3(f)
inline fun make3(f: () -> Int): Int = Made2(f()).n
class Late0(val n: Int) { companion object { init { println("Late0") } } }
class Late1(val n: Int) { companion object { init { println("Late1") } } }
class Late2(val n: Int) { companion object { init { println("Late2") } } }
class Late3(val n: Int) { companion object { init { println("Late3") } } }
class Late4(val n: Int) { companion object { init { println("Late4") } } }
class Late5(val n: Int) { companion object { init { println("Late5") } } }
class Late6(val n: Int) { companion object { init { println("Late6") } } }
class Late7(val n: Int) { companion object { init { println("Late7") } } }
class Late8(val n: Int) { companion object { init { println("Late8") } } }
class Late9(val n: Int) { companion object { init { println("Late9") } } }
class Late10(val n: Int) { companion object { init { println("Late10") } } }
class Late11(val n: Int) { companion object { init { println("Late11") } } }
class Early0(val n: Int) { companion object { init { println("Early0") } } }
class Early1(val n: Int) { companion object { init { println("Early1") } } }
class Early2(val n: Int) { companion object { init { println("Early2") } } }
class Early3(val n: Int) { companion object { init { println("Early3") } } }
class Early4(val n: Int) { companion object { init { println("Early4") } } }
class Early5(val n: Int) { companion object { init { println("Early5") } } }
class Early6(val n: Int) { companion object { init { println("Early6") } } }
class Early7(val n: Int) { companion object { init { println("Early7") } } }
class Early8(val n: Int) { companion object { init { println("Early8") } } }
class In(val n: Int) { companion object { init { println("In") } } }
class Made(val n: Int) { companion object { init { println("Made") } } }
class Made2(val n: Int) { companion object { init { println("Made2") } } }
class Brk(val n: Int) { companion object { init { println("Brk") } } }
class Def(val a: Int, val b: Int = log("default")) { companion object { init { println("Def") } } }
class Def2(val a: Int, val b: Int = listOf(1).map { log("default") }.size) { companion object { init { println("Def2") } } }
open class Base(val n: Int) { companion object { init { println("Base") } } }
class Sub(n: Int) : Base(listOf(1).map { log("super") }.size + n) { constructor(s: String) : this(listOf(s).sumOf { log(it) }) }
fun leave(): Int { while (true) { Brk(log("b") + (if (top == 0) break else 1)) }; return log("never started") }

fun main() {
    println(Late0(try { log("a") } catch (e: Exception) { 0 }).n)
    println(Late1(listOf(1).map { log("a") }.size).n)
    println(Late2(log("a").let { it + 1 }).n)
    println(Late3(if (top == 0) { var k = 0; while (k < 2) { log("w"); k++ }; k } else 0).n)
    println(Late4(IntArray(2) { log("a") }.size).n)
    println(Late5(run(::five)).n)
    println(Late6(tryIn(log("a"))).n)
    println(Late7(cross(1) { log("a") }).n)
    println(Late8(dflt(log("a"))).n)
    println(Late9(apply1(log("a")) { log("r$it") }).n)
    println(Late10(log("z") + In(log("a").let { it }).n).n)
    println(Late11(listOf<Any>(1, "a").filterIsInstance<Int>().size + log("a")).n)
    println(Early0(letIn(log("a"))).n)
    println(Early1(noin(log("a")) { log("l") }).n)
    println(Early2(nested(log("a")) { log("l") }).n)
    println(Early3(apply1(log("a"), later)).n)
    println(Early4(plain { listOf(1).map { log("l") }.size }).n)
    println(Early5(listOf(3, 1).sortedBy { log("s") }.size).n)
    println(Early6(listOf(1, 2).joinToString(",") { "x$it" }.length + log("a")).n)
    println(Early7(listOf(1, 2).chunked(2) { it.size }.size + log("a")).n)
    println(Early8(log("a") + (if (top > 0) 1 else log("b"))).n)
    println(make { log("made") } + make2 { log("made2") })
    println(Def(log("a").let { it + 1 }).b)
    println(Def2(log("a")).b)
    println(Sub("this").n + Sub(log("call")).n)
    println(leave())
}
