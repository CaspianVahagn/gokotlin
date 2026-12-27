// P-719: StringBuilder, ByteBuilder, Regex and Random are compared by identity; all output but that of byteBuilders() is that of JVM Kotlin.
data class D(val b: StringBuilder)
data class N(val b: StringBuilder?, val r: Regex, val rn: Regex?, val rnd: kotlin.random.Random)
class K(val s: StringBuilder) { override fun equals(other: Any?) = other is K && other.s == s
  override fun hashCode() = s.hashCode() }
fun g(x: Any) {
    when (x) {
        is StringBuilder -> println("sb ${x.length}")
        is Regex -> println("re ${x.pattern}")
        is kotlin.random.Random -> println("rnd ${x.nextInt(1)}")
        else -> println("?")
    }
}
fun <T> eq(a: T, b: T) = a == b
fun <T> h(a: T) = a.hashCode() == a.hashCode()
fun main() {
    val a = StringBuilder("a")
    val b = StringBuilder("a")
    println(a.equals(a)); println(a.equals(b)); println(a == b); println(a.hashCode() == a.hashCode()); println(a.hashCode() == b.hashCode())
    println(setOf(a, b, a).size); println(mapOf(a to 1, b to 2)[b]); println(mutableSetOf<StringBuilder>().apply { add(a); add(a) }.size)
    println(HashMap<StringBuilder, Int>().also { it[a] = 1; it[b] = 2 }.size)
    val x: Any = a
    println(x is StringBuilder); println((x as? StringBuilder)?.length); println((x as StringBuilder).append("x")); println(a)
    val y: Any? = 1
    println(y is StringBuilder); println(y as? StringBuilder)
    val z: Any? = null
    println(z is StringBuilder); println(z as? StringBuilder)
    when (x) { is StringBuilder -> println("sb ${x.length}") else -> println("no") }
    println(x == a); println(a == x); println(x == b); println(x.hashCode() == a.hashCode())
    println(listOf(a, b).contains(b)); println(listOf(a).indexOf(b)); println(listOf<Any>(a).contains(a)); println(listOf(a) == listOf(a)); println(listOf(a) == listOf(b))
    println(D(a) == D(a)); println(D(a) == D(b)); println(D(a).hashCode() == D(a).hashCode()); println(setOf(D(a), D(a), D(b)).size)
    println(D(a))
    val r = Regex("a"); val r2 = Regex("a"); val rnd = kotlin.random.Random(1)
    println(r == r); println(r == r2); println(r.equals(r)); println(r.hashCode() == r.hashCode()); println(setOf(r, r2).size)
    println(rnd == rnd); println(rnd.equals(rnd)); println(rnd.hashCode() == rnd.hashCode()); println(setOf(rnd).size)
    val ar: Any = r; val arnd: Any = rnd
    println(ar is Regex); println((ar as? Regex)?.pattern); println(arnd is kotlin.random.Random)
    println(N(a, r, null, rnd) == N(a, r, null, rnd)); println(N(a, r, null, rnd) == N(a, r2, null, rnd)); println(N(null, r, r, rnd) == N(null, r, r, rnd))
    println(N(null, r, null, rnd).hashCode() == N(null, r, null, rnd).hashCode())
    println(Pair(a, 1) == Pair(a, 1)); println(Pair(a, 1) == Pair(b, 1))
    println(K(a) == K(a)); println(K(a) == K(b))
    println(listOf(a, b).distinct().size); println(a === a); println(a != b)
    println(listOf<Any>(a, 1).filterIsInstance<StringBuilder>().size)
    g(StringBuilder("ab")); g(Regex("y")); g(kotlin.random.Random(1)); g(1)
    val c = StringBuilder("a"); val d = StringBuilder("a")
    println(eq(c, c)); println(eq(c, d)); println(h(c))
    val n: StringBuilder? = null
    println(n.hashCode()); println(n?.hashCode()); println(n == null); println(c.equals(null));
    val re = Regex("a")
    val s = linkedSetOf(c, d, c); println(s.size); println(c in s); println(StringBuilder("a") in s)
    val m = linkedMapOf(r to 1); println(m[r]); println(m[Regex("a")])
    val ms = mutableMapOf<kotlin.random.Random, Int>(); val rr = kotlin.random.Random(2); ms[rr] = 3; println(ms[rr]); println(ms.containsKey(rr))
    println(listOf(c, d).associateWith { it.length }.size)
    println(listOf(c, d, c).groupBy { it }.size)
    println(listOf(c, d, c).toSet().size)
    val l: List<Any> = listOf(c); println(l.contains(c)); println(l.contains(d))
    byteBuilders()
}

// ByteBuilder is gokotlin's own: identity too.
data class B(val bytes: ByteBuilder, val more: ByteBuilder?)

fun byteBuilders() {
    val a = ByteBuilder()
    val b = ByteBuilder()
    println(a.equals(a)); println(a.equals(b)); println(a.hashCode() == a.hashCode()); println(a.hashCode() == b.hashCode())
    println(setOf(a, b, a).size); println(mapOf(a to 1, b to 2)[b])
    println(B(a, null) == B(a, null)); println(B(a, b) == B(a, a)); println(B(a, b).hashCode() == B(a, b).hashCode())
    val x: Any = a
    println(x is ByteBuilder); println((x as? ByteBuilder) === a)
}
