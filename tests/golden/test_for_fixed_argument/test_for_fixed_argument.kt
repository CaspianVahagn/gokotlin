// P-785: `IntCell` is a `Cell<Int>`, so no object of a `Cell<Any>` is one in Go; the test is false and the cast fails, as on the JVM: `any(c).(*IntCell)`, as Go does not compile `c.(*IntCell)` on a `CellIface[any]`
open class Cell<out T>(val v: T)
class IntCell(val n: Int) : Cell<Int>(n)
interface Src<out T> { fun next(): T }
class A(val n: Int) : Src<Int> { override fun next() = n }
class AnyA(val n: Int) : Src<Any> { override fun next(): Any = "s$n" }
interface IntSrc : Src<Int>
class B(val m: Int) : IntSrc { override fun next() = m }
sealed class Res<out T> { abstract fun get(): T
    fun isErr(): Boolean = this is Err
    fun msg(): String = if (this is Err) this.m else "ok"
    fun w(): String = when (this) { is Err -> m; is Ok -> "ok" }
}
class Ok<out T>(val x: T) : Res<T>() { override fun get(): T = x }
class Err(val m: String) : Res<Nothing>() { override fun get(): Nothing = throw IllegalStateException(m) }
fun k(c: Cell<Any>): Int { if (c !is IntCell) return -1; return c.n }
fun k2(c: Cell<Any>): Int = if (c is IntCell) c.n else -2
fun k3(c: Cell<Any>): Int = when (c) { is IntCell -> c.n; else -> -3 }
fun k4(c: Cell<Any>?): Int = (c as? IntCell)?.n ?: -4
fun k5(c: Cell<Any>): Int { val t = c as? IntCell; return t?.n ?: -5 }
fun k6(c: Cell<Any>): Boolean = c is IntCell && c.n > 0
fun k7(c: Cell<Any>?): String = when (c) { null -> "null"; is IntCell -> "int ${c.n}"; else -> "other ${c.v}" }
fun j2(c: Src<Any>): Int = try { (c as A).n + c.n } catch (e: ClassCastException) { -6 }
fun j3(c: Src<Any>): String { val t = c is IntSrc; val u = c as? IntSrc; if (c is IntSrc) return "is ${c.next() + 1}"; return "$t ${u == null}" }
fun j4(c: Src<Any>): String = when (c) { is IntSrc -> "i"; is A -> "a${c.n}"; is AnyA -> "any${c.n}"; else -> "?" }
fun j5(c: Src<Any>): String { while (c is A) { return "a${c.n}" }; return if (c !is A || c.n > 3) "no" else "yes" }
fun <T> g(r: Res<T>): String = if (r is Err) r.m else "fine"
fun <T> g2(r: Src<T>): String = when (r) { is A -> "a${r.n}"; else -> "else" }
class Hold(val c: Cell<Any>) { fun q(): Int = if (c is IntCell) c.n else -7 }
fun main() {
    val c = Cell<Any>(1)
    println(k(c)); println(k2(c)); println(k3(c)); println(k4(c)); println(k4(null)); println(k5(c)); println(k6(c)); println(k7(c)); println(k7(null))
    val s: Src<Any> = AnyA(4)
    println(j2(s)); println(j3(s)); println(j4(s)); println(j5(s))
    println(Ok(1).isErr()); println(Ok(1).msg()); println(Ok("a").w())
    println(Err("bad").isErr()); println(Err("bad").msg()); println(Err("bad").w())
    println(g(Ok(2))); println(g(Err("e"))); println(g2(A(3))); println(g2(s)); println(Hold(c).q())
}
