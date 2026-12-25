// P-491: overrides, setters and containers of such a `T?`, `Unit` and suspend functions.
interface Src<T> { fun next(): T?; fun put(x: T?): String; var cur: T? }
class F(val f: (Int) -> Int) : Src<(Int) -> Int> { override fun next(): ((Int) -> Int)? = f; override fun put(x: ((Int) -> Int)?): String = "${x?.invoke(3)} ${x == null} ${x?.let { it(1) }}"; override var cur: ((Int) -> Int)? = null }
class U : Src<() -> Unit> { override fun next(): (() -> Unit)? = null; override fun put(x: (() -> Unit)?): String { x?.invoke(); return if (x != null) "ran" else "none" }; override var cur: (() -> Unit)? get() = { println("cur") }
    set(v) { if (v != null) v() else println("null set") } }
class H : Src<suspend () -> Int> { override fun next(): (suspend () -> Int)? = null; override fun put(x: (suspend () -> Int)?): String = "${x == null}"; override var cur: (suspend () -> Int)? = null }
open class Cell<T>(var v: T?) { fun take(): T? { val o = v; v = null; return o }; fun has(): Boolean = v != null; fun orElse(d: T): T = v ?: d }
class Handlers : Cell<(String) -> Boolean>(null)
class Ev<T> { private val m = mutableMapOf<String, T>(); fun on(k: String, h: T) { m[k] = h }; fun find(k: String): T? = m[k] }
fun plus1(x: Int): Int = x + 1
fun main() {
    val s: Src<(Int) -> Int> = F { it * 2 }; println(s.next()!!(4)); println(s.next()?.invoke(5)); println(s.put(null)); println(s.put(::plus1)); println(s.cur == null); s.cur = { it - 1 }; println(s.cur?.invoke(1)); s.cur = null; println(s.cur)
    val u: Src<() -> Unit> = U(); println(u.next() == null); println(u.put { println("run") }); println(u.put(null)); u.cur?.invoke(); u.cur = { println("set") }; u.cur = null; println(H().put(null)); println((H() as Src<suspend () -> Int>).next() == null)
    val h = Handlers(); println(h.has()); h.v = { it.length > 1 }; println(h.has()); println(h.orElse { false }("ab")); println(h.take()?.invoke("a")); println(h.take() == null); println(h.orElse { true }("")); val any: Any? = h.v; println(any == null)
    val e = Ev<(Int) -> String>(); e.on("a") { "a$it" }; println(e.find("a")?.invoke(1)); println(e.find("b")?.invoke(1)); val f = e.find("a"); if (f != null) println(f(2)); println((e.find("b") ?: { "dflt" })(1))
}
