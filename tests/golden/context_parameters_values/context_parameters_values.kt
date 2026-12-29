// P-810: contexts of many types: captured by flows, objects and coroutines, collections, value types, function values.
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
class Log { val xs = mutableListOf<String>(); fun add(s: String) { xs.add(s); println(s) } }
context(l: Log) fun nums(n: Int): Flow<Int> = flow { for (i in 1..n) { l.add("e$i"); emit(i) } }
context(l: Log) fun seq(n: Int): Sequence<Int> = sequence { for (i in 1..n) { l.add("y$i"); yield(i) } }
context(l: Log) fun lines(): String = buildString { append(l.xs.size); append("!") }
context(m: MutableList<Int>) fun push(x: Int) { m += x; m.add(x + 1) }
context(m: MutableMap<String, Int>, k: String) fun bump() { m[k] = (m[k] ?: 0) + 1; m.merge2(k) }
fun MutableMap<String, Int>.merge2(k: String) { this[k] = getValue(k) * 2 }
context(xs: IntArray) fun sum(): Int { var s = 0; for (x in xs) s += x; xs[0] = 9; return s }
context(n: Long) fun wide(x: Long?): Long = if (x != null) n + x else n
context(p: Pair<Int, String>) fun destr(): String { val (a, b) = p; return "$a$b" }
context(e: Exception) fun rethrow(): Nothing = throw e
context(f: (Int) -> Int) fun use(x: Int) = f(x)
context(_: Log) fun anon(): Runner = object : Runner { override fun go() { contextOf<Log>().add("anon") } }
interface Runner { fun go() }
context(l: Log) fun Runner.wrapped(): Runner = object : Runner { override fun go() { l.add("before"); this@wrapped.go() } }
@JvmInline value class Id(val v: Int)
context(id: Id) fun idv() = id.v
context(b: Boolean) fun flag() = if (b) "on" else "off"
context(l: Log) fun lazyUse(): Lazy<Int> = lazy { l.add("lazy"); 3 }
open class View { protected fun p() = "prot"; context(l: Log) open fun draw(d: Int = 2): String = "v$d" }
class Btn : View() { context(l: Log) override fun draw(d: Int): String { l.add(p()); return "b" + super.draw(d) } }
fun main() = runBlocking {
    with(Log()) {
        nums(2).map { it * 2 }.collect { println(it) }; println(seq(3).take(2).toList()); println(lines())
        anon().go(); anon().wrapped().go(); val z = lazyUse(); println(z.value + z.value); println(Btn().draw()); println((Btn() as View).draw(5))
        val job = launch { add("job"); println(lines()) }; job.join()
    }
    val m = mutableListOf(1); context(m) { push(4) }; println(m)
    val mm = mutableMapOf("a" to 1); context(mm, "a") { bump(); bump() }; println(mm)
    val arr = intArrayOf(1, 2, 3); println(context(arr) { sum() }); println(arr[0])
    context(4L) { println(wide(null)); println(wide(3)) }; context(1 to "x") { println(destr()) }
    try { context(IllegalStateException("boom") as Exception) { rethrow() } } catch (e: Exception) { println(e.message) }
    context({ n: Int -> n * 3 }) { println(use(4)) }; context(Id(8)) { println(idv()) }; context(true) { println(flag()) }
}
