// P-722: an iterator() with a stdlib iterator or an iterator of a subtype as result: Go declares rt.Iterator of the element of the Iterable, a call casts
// back (`x.(rt.ListIterator[int])`), with narrower elements the method returns the view rt.WidenIterator, which a call peels (`rt.Unwiden`)
class It(val n: Int) : Iterator<Int> { var i = 0; override fun next() = i++; override fun hasNext() = i < n; fun left() = n - i }
class R : Iterable<Number> { override fun iterator(): It = It(2) }
class L : Iterable<Int> { override fun iterator(): ListIterator<Int> = listOf(1, 2).listIterator() }
class Ln : Iterable<Any> { override fun iterator(): ListIterator<String> = listOf("a", "b").listIterator() }
class M(val xs: MutableList<Int>) : Iterable<Int> { override fun iterator(): MutableIterator<Int> = xs.iterator() }
class Ml : Iterable<Int> { override fun iterator(): MutableListIterator<Int> = mutableListOf(4, 5).listIterator() }
class D : Iterable<Number> { override fun iterator(): Iterator<Int> = listOf(8, 9).iterator() }
class Q : Iterable<Int?> { override fun iterator(): It = It(2) }
open class O : Iterable<Any> { override fun iterator(): It = It(1) }
class O2 : O() { override fun iterator(): It = It(3) }
class O3 : O()
interface Bag : Iterable<Any> { override fun iterator(): Iterator<Int> }
class B : Bag { override fun iterator() = It(2) }
open class Base : Iterable<Any> { override fun iterator(): Iterator<Any> = listOf<Any>("z").iterator() }
class Sub : Base() { override fun iterator(): It = It(2) }
interface MyIt : Iterator<Int> { fun tag(): String }
class MI : MyIt { var i = 0; override fun next() = i++; override fun hasNext() = i < 2; override fun tag() = "mi" }
class W : Iterable<Number> { override fun iterator(): MyIt = MI() }
interface Shape { val name: String }
class Sq(override val name: String) : Shape
class SqIt : Iterator<Sq> { var i = 0; override fun next() = Sq("s${i++}"); override fun hasNext() = i < 2; fun peek() = "p$i" }
class Shapes : Iterable<Shape> { override fun iterator(): SqIt = SqIt() }
class G<T : Any>(val xs: List<T>) : Iterable<Any> { override fun iterator(): ListIterator<T> = xs.listIterator() }
fun show(x: Iterable<Any?>) { for (i in x) print("$i;"); println() }
fun nums(x: Iterable<Number>) { for (i in x) print(i.toInt() + 1); println() }
fun main() {
    val a: Iterable<Number> = R(); val b: Iterable<Int> = L()
    for (x in a) println(x)
    for (x in b) println(x)
    for (x in R()) println(x + 1)
    for (x in L()) println(x + 1)
    for (x in Ln()) println(x.length)
    for (x in Q()) println(x)
    nums(R()); nums(D()); nums(W())
    show(R()); show(L()); show(Ln()); show(Ml()); show(D()); show(O()); show(O2()); show(O3()); show(B()); show(Base()); show(Sub()); show(W()); show(Shapes().map { it.name }); show(Shapes().map { it.name.length })
    show(G(listOf(7, 8)))
    for (x in G(listOf("qq"))) println(x.length)
    val it = R().iterator(); println(it.next() + 1); println(it.left())
    val li = L().iterator(); li.next(); println(li.previous()); println(li.hasPrevious())
    val ml = Ml().iterator(); ml.next(); ml.set(9); println(ml.previous())
    val m = mutableListOf(1, 2, 3); val mi = M(m).iterator(); mi.next(); mi.remove(); println(m)
    val d = D().iterator(); println(d.next() + 1)
    println(O2().iterator().left()); println(O3().iterator().left()); val o: O = O2(); println(o.iterator().left())
    val bag: Bag = B(); val bi = bag.iterator(); println(bi.next() + 1); for (x in bag) print(x + 1); println()
    println(B().iterator().left()); println(Sub().iterator().left())
    val base: Base = Sub(); for (x in base) print(x); println(base.iterator().next())
    println(W().iterator().tag()); for (x in W()) println(x + 1)
    println(Shapes().iterator().peek()); for (s in Shapes()) println(s.name)
    val ss: Iterable<Shape> = Shapes(); for (s in ss) println(s.name)
    println(R().map { it.toInt() * 2 }); println(R().toList()); println(Q().sumOf { it ?: 0 }); println(Ln().joinToString()); println(L().sum())
    val any: Any = R(); println(any is R)
}
