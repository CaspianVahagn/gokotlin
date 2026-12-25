// P-487: more type arguments of an overridden `T?`: UInt, Short, Sequence, Iterator, Set, Array, Throwable, `List<Int?>`, Comparator, Triple, ByteArray, Number, a generic interface.
interface Source<T> { fun next(): T?; fun put(x: T?): Boolean }
class A1(val v: UInt?) : Source<UInt> { override fun next(): UInt? = v; override fun put(x: UInt?): Boolean = x == v }
class A3(val v: Sequence<Int>?) : Source<Sequence<Int>> { override fun next(): Sequence<Int>? = v; override fun put(x: Sequence<Int>?): Boolean = x == null }
class A4(val v: Iterator<Int>?) : Source<Iterator<Int>> { override fun next(): Iterator<Int>? = v; override fun put(x: Iterator<Int>?): Boolean = x?.hasNext() ?: false }
class A5(val v: Set<String>?) : Source<Set<String>> { override fun next(): Set<String>? = v; override fun put(x: Set<String>?): Boolean = x == v }
class A6(val v: Array<String>?) : Source<Array<String>> { override fun next(): Array<String>? = v; override fun put(x: Array<String>?): Boolean = x?.size == 0 }
class A7(val v: Throwable?) : Source<Throwable> { override fun next(): Throwable? = v; override fun put(x: Throwable?): Boolean = x is IllegalStateException }
class A8(val v: List<Int?>?) : Source<List<Int?>> { override fun next(): List<Int?>? = v; override fun put(x: List<Int?>?): Boolean = x == v }
class A9(val v: Comparator<Int>?) : Source<Comparator<Int>> { override fun next(): Comparator<Int>? = v; override fun put(x: Comparator<Int>?): Boolean = x == null }
class B2(val v: Triple<Int, Int, Int>?) : Source<Triple<Int, Int, Int>> { override fun next(): Triple<Int, Int, Int>? = v; override fun put(x: Triple<Int, Int, Int>?): Boolean = x == v }
class B3(val v: Short?) : Source<Short> { override fun next(): Short? = v; override fun put(x: Short?): Boolean = x != null && v != null }
class B4(val v: ByteArray?) : Source<ByteArray> { override fun next(): ByteArray? = v; override fun put(x: ByteArray?): Boolean = x == null }
class B5(val v: Number?) : Source<Number> { override fun next(): Number? = v; override fun put(x: Number?): Boolean = x is Int }
class B6(val v: Source<Int>?) : Source<Source<Int>> { override fun next(): Source<Int>? = v; override fun put(x: Source<Int>?): Boolean = x?.next() == 3 }
fun <T> sh(s: Source<T>, x: T?): String = "${s.put(x)} ${s.put(null)} ${s.next() == null}"
class In(val n: Int) : Source<Int> { override fun next(): Int? = n; override fun put(x: Int?) = x == n }
fun main() {
    println(sh(A1(3u), 3u)); println(A1(null).next()); println(A1(4u).next())
    println(A3(sequenceOf(1, 2)).next()?.sum()); println(A3(null).put(sequenceOf(1))); println(sh(A3(null), null)); 
    println(sh(A5(setOf("a")), setOf("a"))); println(A5(null).next()); println(A6(arrayOf("a")).next()?.size); println(sh(A6(null), arrayOf())); println(A7(IllegalStateException("i")).next()?.message); println(sh(A7(null), IllegalStateException("k")))
    println(A8(listOf(1, null)).next()); println(sh(A8(listOf(2, null)), listOf(2, null))); println(A9(null).put(null)); println(B2(Triple(1, 2, 3)).next()?.third); println(sh(B2(null), Triple(1, 1, 1)))
    println(sh(B3(3), 3)); println(B3(4).next()?.plus(1)); println(B4(byteArrayOf(1, 2)).next()?.size); println(sh(B4(null), byteArrayOf()))
    println(B5(3).next()); println(B5(null).put(4)); println(B5(2.5).next()?.toInt()); println(B6(In(3)).next()?.next()); println(B6(null).put(In(3))); println(sh(B6(null), In(4)))
}
