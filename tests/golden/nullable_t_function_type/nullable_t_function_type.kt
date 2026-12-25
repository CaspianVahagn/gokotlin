// P-491: a `T?` whose type argument is a function type: the Go func, whose nil is null.
fun <T> id(x: T?): T? = x
class Bx<T>(var v: T?) { fun g(): T? = v; fun s(x: T?) { v = x } }
interface Source<T> { fun next(): T?; fun put(x: T?): String; val p: T? }
class F(val f: (() -> Int)?) : Source<() -> Int> { override fun next(): (() -> Int)? = f; override fun put(x: (() -> Int)?): String = if (x == null) "nul" else "f${x()}"; override val p: (() -> Int)? get() = f }
fun <T> eq(x: T?): Boolean = x == null
fun five() = 5
fun <T> first(xs: List<T>): T? = xs.firstOrNull()
fun <T> orElse(x: T?, d: T): T = x ?: d
fun main() {
    val f: (() -> Int)? = id<() -> Int>(::five); println(f?.invoke()); println(id<() -> Int>(null) == null); println(id<() -> Int>({ 6 })!!()); println(eq<() -> Int>(null)); println(eq<() -> Int> { 1 })
    val b = Bx<() -> Int>(null); println(b.g() == null); b.v = { 3 }; println(b.v?.invoke()); println(b.g()!!()); b.s(null); println(b.v == null); b.s(::five); println(b.g()?.invoke())
    val s: Source<() -> Int> = F { 9 }; println(s.next()?.invoke()); println(s.put(null)); println(s.put { 4 }); println(s.p!!()); println(F(null).next() == null); println(F(null).p?.invoke()); println(F(null).put(::five))
    println(first(listOf({ 1 }, { 2 }))?.invoke()); println(first(emptyList<(Int) -> Int>())?.invoke(2)); println(orElse<(Int) -> Int>(null) { it * 2 }(4))
    val h: (String) -> Unit = { println("h$it") }; id<(String) -> Unit>(h)?.invoke("i"); val n: Any? = id<() -> Int>(null); println(n == null)
    val q: (() -> Int)? = null; println(id(q) == null); println(id(q ?: ::five)?.invoke())
}
