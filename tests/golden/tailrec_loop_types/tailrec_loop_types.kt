// P-807: `tailrec` members, extensions, generic functions, nullable and pair results, `when` over a sealed type, `sequence` helpers
const val DEEP = 50_000_000

class Node(val v: Int, var next: Node?) {
    tailrec fun same(n: Int): Int = if (n == 0) v else same(n - 1)
    // another receiver: Kotlin counts it as no tail call and warns
    tailrec fun last(): Node = if (next == null) this else next!!.last()
}
tailrec fun Node.end(n: Int): Node = if (n == 0 || next == null) this else next!!.end(n - 1)
tailrec fun String.strip(): String = if (startsWith("-")) drop(1).strip() else this
tailrec fun Int.fact(acc: Long = 1): Long = if (this <= 1) acc else (this - 1).fact(acc * this)
object Obj { tailrec fun f(n: Int): Int = if (n == 0) 1 else f(n - 1); tailrec fun g(n: Int): Int = if (n == 0) 2 else Obj.g(n - 1) }
class Comp { companion object { tailrec fun c(n: Int): Int = if (n == 0) 3 else c(n - 1) } }
interface Named {
    val name: String
    private tailrec fun rep(n: Int, s: String): String = if (n == 0) s else rep(n - 1, s + name)
    fun show(n: Int) = rep(n, "")
}
class Nm(override val name: String) : Named
open class Op(val step: Int) {
    open fun by() = step
    tailrec fun walk(n: Int, acc: Int): Int = if (n <= 0) acc else walk(n - by(), acc + 1)
}
class Op2 : Op(1) { override fun by() = 2 }
abstract class Sink<T> { abstract fun put(n: Int): T }
class USink : Sink<Unit>() { override tailrec fun put(n: Int) { if (n > 0) put(n - 1) else println("put") } }
class USink2 : Sink<Unit>() { override tailrec fun put(n: Int): Unit = if (n > 0) { print(n); put(n - 1) } else println("put2") }
fun <T> useSink(s: Sink<T>, n: Int): T = s.put(n)
class Gn<T>(var v: T) { tailrec fun <R> conv(x: T, r: R, n: Int, f: (T, R) -> R): R { v = x; return if (n == 0) r else conv(x, f(x, r), n - 1, f) } }
class Mt(val x: Int) {
    tailrec operator fun invoke(n: Int): Int = if (n == 0) x else invoke(n - 1)
    tailrec infix fun plus(n: Int): Int = if (n == 0) x else this plus (n - 1)
}
sealed interface Ex { data class Num(val v: Int) : Ex; data class Neg(val e: Ex) : Ex; data class Add(val a: Ex, val b: Ex) : Ex }
tailrec fun size(e: Ex, acc: Int = 0): Int = when (e) { is Ex.Num -> acc; is Ex.Neg -> size(e.e, acc + 1); is Ex.Add -> size(e.b, acc + 1) }
tailrec fun unitSealed(e: Ex) { when (e) { is Ex.Num -> println("num"); is Ex.Neg -> unitSealed(e.e); is Ex.Add -> { print("add "); unitSealed(e.b) } } }
tailrec fun <T> dropG(xs: List<T>, n: Int): List<T> = if (n == 0) xs else dropG(xs.drop(1), n - 1)
tailrec fun <A> fold(xs: List<A>, i: Int, acc: String, f: (String, A) -> String): String = if (i == xs.size) acc else fold(xs, i + 1, f(acc, xs[i]), f)
tailrec fun <T> lastOf(x: T?, xs: List<T>, i: Int): T? = if (i == xs.size) x else lastOf(xs[i], xs, i + 1)
tailrec fun opt(n: Int?, s: String?): String = if (n == null) "null $s" else if (n == 0) opt(null, null) else opt(n - 1, "s$n")
tailrec fun pair(n: Int, a: Int): Pair<Int, String> = if (n == 0) a to "p" else pair(n - 1, a + 1)
tailrec fun nul(n: Int): Int? = if (n < 0) null else if (n == 0) 7 else nul(n - 1)
tailrec fun anyR(n: Int, x: Any?): Any? = if (n == 0) x else anyR(n - 1, if (n % 2 == 0) n else null)
tailrec fun never(n: Int): Nothing { if (n == 0) throw IllegalStateException("never"); never(n - 1) }
tailrec fun <K, V> look(m: Map<K, V>, ks: List<K>, i: Int): V? = if (i >= ks.size) null else m[ks[i]] ?: look(m, ks, i + 1)
tailrec fun <T> nullT(x: T?, y: T?, n: Int): T? = if (n == 0) x else nullT(y, x, n - 1)
@JvmInline value class Id(val s: String) { override fun toString() = "#$s" }
tailrec fun ids(i: Id?, n: Int): Id? = if (n == 0) i else ids(if (i == null) Id("x") else if (n % 2 == 0) null else Id(i.s + n), n - 1)
tailrec fun pairN(n: Int, p: Pair<Int, String>?): Pair<Int, String>? = if (n == 0) p else pairN(n - 1, if (n % 2 == 0) null else n to "v")
tailrec fun safe(n: Int?): Int { val m = n?.let { it - 1 } ?: return -1; return if (m <= 0) m else safe(m) }
tailrec fun orNull(x: String?): String = x?.takeIf { it.length > 2 } ?: orNull((x ?: "") + "z")
// other type arguments than its own: a Go variable has one type, so these stay calls, with a warning
tailrec fun <A, B> flip(a: A, b: B, n: Int): String = if (n == 0) "$a $b" else flip(b, a, n - 1)
tailrec fun <T> widen(x: T, n: Int): String = if (n == 0) "$x" else widen<Any?>(x, n - 1)
tailrec suspend fun SequenceScope<Int>.down(n: Int) { if (n > 0) { yield(n); down(n - 1) } }
tailrec suspend fun SequenceScope<Int>.downv(n: Int, acc: Int): Int { if (n == 0) return acc; yield(n); return downv(n - 1, acc + n) }

fun main() {
    val ring = Node(1, null); ring.next = Node(2, ring)
    println("${ring.same(DEEP)} ${ring.end(DEEP).v} ${Node(1, Node(3, null)).last().v} ${10.fact()} ${"--x-".strip()} ${Obj.f(3) + Obj.g(4) + Comp.c(DEEP)}")
    println("${Nm("ab").show(3)} ${Op2().walk(9, 0)} ${Gn(1).conv(2, "r", 2) { a, b -> "$a$b" }} ${Mt(4)(3)} ${Mt(4) plus 3}"); USink().put(3); useSink(USink2(), 2)
    var e: Ex = Ex.Num(1); repeat(1_000_000) { e = if (it % 2 == 0) Ex.Neg(e) else Ex.Add(Ex.Num(it), e) }; println(size(e)); unitSealed(Ex.Neg(Ex.Add(Ex.Num(1), Ex.Num(2))))
    println(dropG(listOf("a", "b", "c"), 2)); println(fold(listOf(1, 2, 3), 0, "") { a, x -> "$a$x" }); println("${lastOf(null, listOf(1, 2), 0)} ${lastOf(null, listOf<String?>("q", null), 0) == null}")
    println("${opt(3, "x")} ${pair(3, 1)} ${nul(3)} ${nul(-1) == null} ${anyR(3, "x")} ${anyR(1, "x") == null}"); try { never(3) } catch (e: IllegalStateException) { println(e.message) }
    println("${look(mapOf("a" to 1), listOf("z", "a"), 0)} ${look(mapOf("a" to 1), listOf("z"), 0) == null} ${nullT("a", null, 3) == null} ${ids(null, 1)} ${ids(null, 2) == null} ${pairN(1, null)} ${pairN(0, null) == null} ${safe(4)} ${orNull(null)}")
    println("${flip(1, "b", 3)} ${widen(3, 2)}")
    println(sequence { down(4); yield(downv(3, 0)) }.toList()); println(sequence { down(5_000_000) }.count())
}
