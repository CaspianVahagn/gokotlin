// P-507: `o.f(*arr)` never changes `arr`, whichever body runs: an override, an inherited body, the delegate of `I by b`, an entry of an enum, a lambda made an object. No copy where no body writes.
interface I { fun f(vararg xs: Int): Int }
open class A { open fun f(vararg xs: Int): Int { xs[0]++; return xs[0] } }
class AI : A(), I
class R : I { override fun f(vararg xs: Int): Int = xs.sum() }
interface Rd { fun g(vararg xs: String): String }
class Rd1 : Rd { override fun g(vararg xs: String): String = xs.joinToString("+") }
class Rd2 : Rd { override fun g(vararg xs: String): String { var s = ""; for (x in xs) s += x; return s + xs.size } }
open class Base { open fun h(vararg xs: Int): Int = xs.size }
class D1 : Base() { override fun h(vararg xs: Int): Int { val k = super.h(*xs); return k + 1 } }
class W(private val b: I) : I by b
class W2(private val b: Rd) : Rd by b
abstract class G<T> { abstract fun p(vararg xs: T): Int }
class GS : G<String>() { override fun p(vararg xs: String): Int { xs.sort(); return xs.size } }
abstract class GI : I { fun twice(a: IntArray) = f(*a) + f(*a) }
class GI1 : GI() { override fun f(vararg xs: Int): Int { xs.reverse(); return xs[0] } }
enum class E { X { override fun e(vararg xs: Int): Int { xs[0] = 3; return 1 } }, Y { override fun e(vararg xs: Int) = xs[0] }; abstract fun e(vararg xs: Int): Int }
object O : Base() { var kept: IntArray = intArrayOf(); override fun h(vararg xs: Int): Int { kept = xs; return 0 } }
sealed interface S { fun s(vararg xs: Int, n: Int): Int }
class S1 : S { override fun s(vararg xs: Int, n: Int): Int { xs[0] = n; return xs[0] } }
fun max3(vararg xs: Int): Int = xs.contains(3).let { if (it) 1 else 0 }
fun sorted(vararg xs: Int): List<Int> = xs.sorted()
fun cp(vararg xs: Int): IntArray = xs.copyOf()
fun lst(vararg xs: String): List<String> = xs.asList()
fun lst2(vararg xs: String): List<String> = xs.toList()
fun same(xs: IntArray, vararg ys: Int): Boolean = xs === ys
fun late(vararg xs: Int): Int { val f = { xs[0] = 1; 2 }; return f() }
fun loc(vararg xs: Int): Int { fun g() { xs[0] = 1 }; g(); return 2 }
fun main() {
    val a = intArrayOf(1, 2, 3)
    val i: I = AI(); println(i.f(*a)); println(a[0])
    println(AI().f(*a)); println(a[0])
    println((R() as I).f(*a))
    val s = arrayOf("b", "a")
    for (r in listOf(Rd1(), Rd2())) println(r.g(*s))
    println((D1() as Base).h(*a))
    println(W(AI()).f(*a)); println(a[0])
    println((W(W(R())) as I).f(*a)); println(a[0])
    println(W2(Rd1()).g(*s))
    val g: G<String> = GS(); println(g.p(*s)); println(s[0])
    println(GI1().twice(a)); println(a[0])
    for (e in E.entries) println(e.e(*a)); println(a[0])
    O.h(*a); a[0] = 50; println(O.kept[0])
    val z: S = S1(); println(z.s(*a, n = 4)); println(a[0])
    println(max3(*a)); println(sorted(*a)); val c = cp(*a); a[0] = 1; println(c[0])
    val l = lst(*s); val l2 = lst2(*s); s[0] = "zz"; println(l); println(l2)
    println(same(a, *a)); println(late(*a)); println(a[0]); a[0] = 7; println(loc(*a)); println(a[0])
    val an = object : I { override fun f(vararg xs: Int): Int { xs[1] = 0; return 0 } }
    an.f(*a); println(a[1])
}
