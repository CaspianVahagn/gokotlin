// P-543: an operand keeps its temporary where something between it and its use can change its value or fail in its place.
class Cell(var n: Int) {
    val id: Int = n
    fun peek(): Int = n
    fun bump(): Int { n += 1; return n }
    val computed: Int get() = n * 10
    val slow: Int by lazy { trace("lazy"); n }
}
var log = ""
fun trace(s: String): Int { log += s; return s.length }
var total = 1
fun readTotal(): Int = total
fun addTotal(): Int { total += 5; return total }

open class Base(val v: Int) { open fun score(c: Cell): Int = v }
class Loud(v: Int) : Base(v) { override fun score(c: Cell): Int { c.n = 100; return v } }

fun changedField(c: Cell) = c.n + c.bump() + c.n
fun pureCall(c: Cell) = c.n + c.peek() + c.n
fun getter(c: Cell) = c.computed + c.bump()
fun getterAfter(c: Cell) = c.bump() + c.computed
fun lazyRead(c: Cell) = c.n + c.slow + c.bump()
fun openMember(c: Cell, b: Base) = c.n + b.score(c)
fun globals() = total + addTotal() + readTotal()
fun globalsPure() = total + readTotal()

fun index(xs: IntArray, i: Int): Int = xs[i]
fun fails(s: String): Int { throw IllegalStateException(s) }
fun quietFail(n: Int): Int { if (n > 2) throw IllegalArgumentException("n=$n"); return n }
fun attempt(f: () -> Int): String = try { f().toString() } catch (e: IndexOutOfBoundsException) { "index" } catch (e: IllegalArgumentException) { "arg" } catch (e: ArithmeticException) { "div" } catch (e: IllegalStateException) { "state" }

class Pt(val x: Int, val y: Int) { fun plus(o: Pt) = Pt(x + o.x, y + o.y); fun len() = x * x + y * y }
class Noisy(val x: Int) { init { log += "N" } }
class Grow(var xs: MutableList<Int>) { fun grow(): Int { xs = mutableListOf(9, 9); return xs.size }; fun size() = xs.size }
class Late { lateinit var s: String; fun len() = s.length }

fun args(vararg xs: Int) = xs.joinToString(",")
fun rec(n: Int): Int = if (n <= 0) 0 else 1 + rec(n - 1)
fun loops(n: Int): Int { var i = 0; while (i < n) i++; return i }

fun captured(): String {
    var k = 1
    val f = { k += 10; k }
    val a = k + f() + k
    fun local(): Int { k = 0; return 1 }
    val b = k + local() + k
    return "$a $b"
}
fun handler(p: Handler, q: Handler) { p.run(p.next(q)) }
class Handler(val name: String) {
    var run: (Int) -> Unit = { println("$name old $it") }
    fun next(q: Handler): Int { run = { println("$name new $it") }; return 1 }
}
fun tried(c: Cell): Int = c.n + try { c.bump(); fails("x") } catch (e: IllegalStateException) { c.n } + c.n
fun hoisted(c: Cell, on: Boolean) = args(c.n, c.peek(), if (on) c.bump() else 0, c.n)
fun hoistedPure(c: Cell, on: Boolean) = args(c.n, c.peek(), if (on) c.id else 0, c.n)
fun early(c: Cell, x: Int?): Int { val s = args(c.n, c.peek(), x ?: return -c.n, c.n); return s.length }
fun name(c: Cell, s: String) = c.n.toString() + s.trim() + s.last().code + c.bump()

fun main() {
    println(changedField(Cell(1))); println(pureCall(Cell(1))); println(getter(Cell(1))); println(getterAfter(Cell(1)))
    println(lazyRead(Cell(3))); println(openMember(Cell(4), Loud(2))); println(openMember(Cell(4), Base(2)))
    println(globals()); println(globalsPure())
    val xs = intArrayOf(1, 2, 3)
    println(attempt { xs[7] + quietFail(9) }); println(attempt { quietFail(9) + xs[7] }); println(attempt { xs[7] + index(xs, 9) + quietFail(9) })
    println(attempt { xs[1] / (xs[0] - 1) + quietFail(5) }); println(attempt { quietFail(5) + xs[1] / (xs[0] - 1) })
    println(attempt { xs[7] + fails("s") }); println(attempt { fails("s") + xs[7] }); println(attempt { xs[0] + quietFail(1) + xs[2] })
    val p = Pt(1, 2)
    println(p.plus(Pt(3, 4)).len() + p.len())
    log = ""; println("$log ${Noisy(1).x} $log")
    val g = Grow(mutableListOf(1)); println(args(g.xs.size, g.grow(), g.xs.size, g.size()))
    println(try { args(g.xs.size, Late().len()) } catch (e: UninitializedPropertyAccessException) { "late" })
    println(args(total, rec(3), loops(4), total)); println(captured())
    handler(Handler("p"), Handler("q"))
    println(tried(Cell(1))); println(hoisted(Cell(1), true)); println(hoistedPure(Cell(1), true)); println(early(Cell(1), null)); println(early(Cell(1), 2))
    println(name(Cell(5), " ab "))
}
