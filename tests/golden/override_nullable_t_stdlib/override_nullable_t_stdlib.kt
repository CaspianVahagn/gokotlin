// P-487: results of stdlib functions (`find`, `minOrNull`, `reduceOrNull`, ...) as the `T?` of an override; default and named arguments, data class copy.
interface Src<T> { fun next(): T? ; fun put(x: T?, y: T?): Int = if (x == y) 1 else 0 }
enum class E { A, B }
@JvmInline value class Id(val v: Int)
@JvmInline value class Seg2(val v: String)
class P<T>(val a: T?, val b: T? = null) { override fun toString() = "$a/$b" }
data class Q<T>(val a: T?, var b: T?)
sealed interface R<out T> { fun orNull(): T? }
class Ok<T>(val v: T) : R<T> { override fun orNull(): T? = v }

class S1(val xs: List<Int>) : Src<Int> {
    override fun next(): Int? { for (x in xs) { if (x > 5) return xs.getOrNull(x) ; if (x == 3) return x }; return when { xs.isEmpty() -> xs.firstOrNull(); xs.size == 1 -> run { null }; else -> xs.find { it == 2 } ?: xs.getOrNull(100) } }
}
class S2(val xs: List<Int>) : Src<Int> {
    override fun next(): Int? = try { xs.first(); xs.getOrNull(1) } catch (e: NoSuchElementException) { xs.getOrNull(0) } finally { print(".") }
}
class S3(val xs: List<E>) : Src<E> { override fun next(): E? = xs.minByOrNull { it.name } ?: run { null }; override fun put(x: E?, y: E?): Int = super.put(x, y) + 10 }
class S4(val xs: List<Id>) : Src<Id> { override fun next(): Id? = xs.getOrNull(0); override fun put(x: Id?, y: Id?): Int = (x?.v ?: -1) + (y?.v ?: -1) }
class S5(val xs: List<Double>) : Src<Double> { override fun next(): Double? = xs.minOrNull(); }
class S6(val xs: List<Boolean>) : Src<Boolean> { override fun next(): Boolean? = xs.firstOrNull { it } }
class S7(val xs: List<Long>) : Src<Long> { override fun next(): Long? = xs.reduceOrNull { a, b -> a + b } }
class S8(val m: Map<String, String>) : Src<String> { override fun next(): String? = m.keys.toList().firstOrNull { m[it] == "q" } ?: m.values.toList().firstOrNull() }
class S9(val xs: List<Pair<Int, String>>) : Src<Pair<Int, String>> { override fun next(): Pair<Int, String>? = xs.firstOrNull { it.first == 2 } }
class S10(val xs: IntArray) : Src<Int> { override fun next(): Int? = xs.toList().getOrNull(1) }
class S11(val xs: Array<Int?>) : Src<Int> { override fun next(): Int? = xs.toList().getOrNull(1) }
inline fun pick(b: Boolean, f: () -> Int?): Int? = if (b) f() else null
class S12(val b: Boolean) : Src<Int> { override fun next(): Int? = pick(b) { listOf(1).getOrNull(2) } }
class S13(val b: Boolean) : Src<Int> { override fun next(): Int? { listOf(1, 2).forEach { if (it == 2 && b) return listOf(8).getOrNull(0) }; return pick(false) { 3 } } }
suspend fun <T> pull(s: Src<T>): T? = s.next()
fun main() {
    println(P<Int>(listOf(1).getOrNull(2))); println(P(listOf(1).getOrNull(0), listOf(2).getOrNull(4))); println(P<Int>(b = run { null }, a = 3))
    val q = Q<Int>(emptyList<Int>().firstOrNull(), run { null }); println(q); q.b = listOf(1).getOrNull(3); println(q.copy(a = listOf(9).getOrNull(0))); println(q == Q<Int>(null, null))
    val rs: List<R<Int>> = listOf(Ok(4)); println(rs[0].orNull())
    for (l in listOf(emptyList(), listOf(1), listOf(1, 2), listOf(1, 4), listOf(3, 9), listOf(9, 1))) { println(S1(l).next()); println(S2(l).next()) }
    val s3 = S3(listOf(E.B, E.A)); println(s3.next()); println(S3(emptyList()).next()); println(s3.put(s3.xs.getOrNull(3), run { null })); println(s3.put(E.A, null))
    println(S4(listOf(Id(3))).next()?.v); println(S4(emptyList()).put(listOf(Id(2)).getOrNull(0), listOf(Id(2)).getOrNull(1)))
    println(S5(listOf(2.5, 1.5)).next()); println(S5(emptyList()).next()); println(S6(listOf(true)).next()); println(S6(emptyList()).next()); println(S7(listOf(1L, 2L)).next()); println(S7(emptyList()).next())
    println(S8(mapOf("a" to "q")).next()); println(S8(emptyMap()).next()); println(S9(listOf(2 to "x")).next()); println(S9(emptyList()).next())
    println(S10(intArrayOf(1, 2)).next()); println(S10(intArrayOf()).next()); println(S11(arrayOf(1, null)).next()); println(S11(arrayOf(null, 4)).next())
    println(S12(true).next()); println(S12(false).next()); println(S13(true).next()); println(S13(false).next())
    println(S1(emptyList()).put(y = listOf(1).getOrNull(1), x = listOf(1).getOrNull(0)))
}
