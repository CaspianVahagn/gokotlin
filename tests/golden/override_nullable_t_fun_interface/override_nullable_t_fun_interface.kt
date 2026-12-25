// P-487: a class that implements a `fun interface` with a `T?`.
fun interface Src<T> { fun next(): T? }
fun interface Sink<T> { fun put(x: T?): String }
class I(val n: Int?) : Src<Int> { override fun next(): Int? = n }
class S : Sink<Int> { override fun put(x: Int?): String = "s$x" }
fun use(s: Src<Int>): Int = s.next() ?: -1
fun main() { println(use(I(3))); println(use(I(null))); println(I(4).next()); val s: Sink<Int> = S(); println(s.put(null)); println(S().put(3)); }
