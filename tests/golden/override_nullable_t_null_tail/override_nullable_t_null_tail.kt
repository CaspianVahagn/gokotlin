// P-487: the null that an inlined stdlib call leaves as the value of an override with a `T?` (`xs.getOrNull(1)`, `run { null }`) is rt.None, also as an argument.
interface Source<T> { fun next(): T?; val peek: T?; fun put(x: T?): String = "d" }
class A(val xs: List<Int>, val m: Map<String, Int>) : Source<Int> {
    override fun next(): Int? = xs.getOrNull(1)
    override val peek: Int? get() = m["a"]
    override fun put(x: Int?): String = "$x"
}
class A2(val xs: List<Int>) : Source<Int> {
    override fun next(): Int? = xs.firstOrNull { it > 1 }
    override val peek: Int? get() = xs.maxOrNull()
}
class A3(val xs: List<String>) : Source<String> {
    override fun next(): String? = xs.lastOrNull()
    override val peek: String? get() = xs.find { it.length > 1 }
}
class A4(val s: String) : Source<Int> {
    override fun next(): Int? = s.toIntOrNull()
    override val peek: Int? get() = s.takeIf { it.length > 1 }?.length
}
class A5(val s: String) : Source<Char> {
    override fun next(): Char? = s.toList().getOrNull(3)
    override val peek: Char? get() { return s.toList().firstOrNull() }
}
class A6 : Source<Int> {
    override fun next(): Int? = runCatching { "z".toInt() }.getOrNull()
    override val peek: Int? get() = run { null }
}
class A7(var o: Int?) : Source<Int> {
    override fun next(): Int? = o?.let { it + 1 } ?: listOf(4).getOrNull(0)
    override val peek: Int? get() = let { o }.also { o = null }
}
class G<T>(val xs: List<T>) { fun f(): T? = xs.toList().getOrNull(3); val p: T? get() = xs.firstOrNull() }
fun main() {
    val a = A(listOf(1, 2), mapOf("a" to 1)); println("${a.next()} ${a.peek}")
    println(a.put(listOf(5).getOrNull(1))); println(a.put(listOf(5).getOrNull(0))); println((a as Source<Int>).put(listOf(5).firstOrNull()))
    println(a.put(null)); println(a.put(if (a.xs.size > 1) null else 3)); println(a.put(mapOf(1 to 2)[1])); println(a.put(run { null }))
    println(A(emptyList(), emptyMap()).next()); println(A(emptyList(), emptyMap()).peek)
    println("${A2(listOf(1, 2)).next()} ${A2(emptyList()).peek}"); println("${A3(listOf("x", "yy")).next()} ${A3(listOf("x")).peek}")
    println("${A4("12").next()} ${A4("q").next()} ${A4("q").peek} ${A4("qq").peek}"); println("${A5("abcd").next()} ${A5("").peek}")
    println("${A6().next()} ${A6().peek}"); val s = A7(1); println("${s.next()} ${s.peek} ${s.next()}")
    println("${G(listOf(1)).f()} ${G(listOf("k")).p}")
}
