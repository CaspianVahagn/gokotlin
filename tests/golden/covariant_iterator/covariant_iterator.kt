// P-699: an iterator() with its own iterator class as result is an rt.Iterable: Go declares rt.Iterator, a call casts back
class It(val n: Int) : Iterator<Int> { var i = 0; override fun next() = i++; override fun hasNext() = i < n; fun left() = n - i }
open class R(val n: Int) : Iterable<Int> { override fun iterator(): It = It(n) }
class R2 : R(3)
class Deep : R(1) { override fun iterator(): It = It(4) }
interface Bag : Iterable<Int> { override fun iterator(): It }
class B : Bag { override fun iterator(): It = It(2) }
class GIt<T>(val xs: List<T>) : Iterator<T> { var i = 0; override fun next() = xs[i++]; override fun hasNext() = i < xs.size; fun peek() = xs[0] }
class G<T>(val xs: List<T>) : Iterable<T> { override fun iterator(): GIt<T> = GIt(xs) }
class In(val e: Int) : Iterator<Int> { var i = e; override fun next() = i--; override fun hasNext() = i > 0 }
class Coll : Iterable<Int> { override fun iterator(): Iterator<Int> = In(2) }
fun show(x: Iterable<Int>) { for (i in x) print(i); println() }
fun main() {
    val i: Iterable<Int> = R(2); for (x in i) println(x)
    for (x in R(2)) println(x)
    show(R(2)); show(R2()); show(Deep()); show(B()); show(G(listOf(7, 8)))
    val it = R(2).iterator(); println(it.next()); println(it.left())
    println(R2().iterator().left()); println(Deep().iterator().left())
    val bag: Bag = B(); println(bag.iterator().left()); for (x in bag) print(x); println()
    println(G(listOf("a")).iterator().peek().length); for (s in G(listOf("q", "r"))) print(s); println()
    println(R(3).map { it * 2 }); println(R(3).toList()); println(B().sum()); println(G(listOf(1)).joinToString())
    val any: Any = R(1); println(any is R)
    R(2).iterator()
    show(Coll())
    val o = object : Iterable<Int> { override fun iterator(): It = It(2) }; show(o); println(o.iterator().left())
}
