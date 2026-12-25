// P-507: a function that keeps its `vararg` array (a property, a lambda, a constructor body) gets a copy too: later writes of the caller are not seen, nor those of the function by the caller.
interface I { fun grow(vararg xs: Int): Int }
class C : I { override fun grow(vararg xs: Int): Int { xs[0] = 9; return xs[0] } }
open class A { open fun f(vararg xs: Int): Int { xs[0] = 7; return xs.size } }
class B : A() { fun g(vararg xs: Int) = super.f(*xs) }
class H(vararg val xs: Int)
class H2(vararg xs: Int) { val ys = xs }
class H3(vararg xs: Int) { val s: Int; init { xs[0] = 100; s = xs[0] } }
class H4(vararg xs: Int) { val s: () -> Int = { xs[0] } }
open class P(vararg xs: Int) { init { xs[0] = 55 } }
class Q(vararg xs: Int) : P(*xs) { val z = xs[0] }
fun d(vararg xs: Int, y: Int = run { xs[0] = 77; 1 }): Int = xs[0] + y
fun keep(vararg xs: Int): () -> Int = { xs[0] }
fun main() {
    val a = intArrayOf(1, 2); (C() as I).grow(*a); println(a[0])
    val c = intArrayOf(1, 2); B().f(*c); println(c[0]); B().g(*c); println(c[0])
    val h = H(*a); a[0] = 5; println(h.xs[0])
    val h2 = H2(*a); a[0] = 6; println(h2.ys[0])
    val h3 = H3(*a); println(a[0])
    val h4 = H4(*a); a[0] = 8; println(h4.s())
    val q = Q(*a); println(a[0]); println(q.z)
    println(d(*a)); println(a[0])
    val k = keep(*a); a[0] = 33; println(k())
}
