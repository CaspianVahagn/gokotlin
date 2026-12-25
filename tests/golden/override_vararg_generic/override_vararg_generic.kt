// P-492: an override with a `vararg` of a member of a generic supertype: of a concrete type, of `T`, not last, with a `T?`, `super.f(*xs)`, `by`.
interface C<T> { fun all(vararg xs: Int): T; fun opt(t: T?, vararg xs: Int): T?; fun two(n: Int, vararg s: String): Int = n + s.size }
class IC : C<Int> { override fun all(vararg xs: Int): Int = xs.sum(); override fun opt(t: Int?, vararg xs: Int): Int? = if (xs.size == 0) t else xs[0] }
class SC : C<String> { override fun all(vararg xs: Int): String = xs.joinToString("-"); override fun opt(t: String?, vararg xs: Int): String? = t?.let { it + xs.size }; override fun two(n: Int, vararg s: String): Int = super.two(n, *s) * 10 }
interface E<T> { fun el(vararg xs: T): Int; fun mid(vararg xs: T, k: Int): String }
class SE : E<String> { override fun el(vararg xs: String): Int { var n = 0; for (x in xs) n += x.length; return n }; override fun mid(vararg xs: String, k: Int): String = xs.joinToString(",") + k }
class NE : E<Int?> { override fun el(vararg xs: Int?): Int = xs.count { it == null }; override fun mid(vararg xs: Int?, k: Int): String = "${xs.size}/$k" }
class Dog(val n: String)
class DE : E<Dog> { override fun el(vararg xs: Dog): Int = xs.size; override fun mid(vararg xs: Dog, k: Int): String = xs.map { it.n }.toString() + k }
class LE<A> : E<List<A>> { override fun el(vararg xs: List<A>): Int = xs.map { it.size }.sum(); override fun mid(vararg xs: List<A>, k: Int): String = "${xs[k]}" }
class KE<A> : E<A> { override fun el(vararg xs: A): Int = xs.size; override fun mid(vararg xs: A, k: Int): String = "${xs[k]}" }
abstract class B<T>(val d: T) { abstract fun pick(vararg xs: String): T; open fun def(vararg xs: String): T = d; open fun grow(vararg xs: Int): Int { xs[0] = 9; return xs[0] } }
open class IB : B<Int>(7) { override fun pick(vararg xs: String): Int = xs.size; override fun def(vararg xs: String): Int = super.def(*xs) + xs.size }
class IB2 : IB() { override fun pick(vararg xs: String): Int = super.pick(*xs, "z") * 2; override fun grow(vararg xs: Int): Int = super.grow(*xs) }
interface J : C<Int> { override fun all(vararg xs: Int): Int }
class JI : J { override fun all(vararg xs: Int): Int = -xs.size; override fun opt(t: Int?, vararg xs: Int): Int? = null }
class By(c: C<Int>) : C<Int> by c
fun <T> run2(c: C<T>, vararg xs: Int): String = "${c.all(*xs)} ${c.all()} ${c.all(1, 2)} ${c.opt(null, *xs)} ${c.two(3, "a", "b")}"
fun main() {
    println(run2(IC(), 4, 5)); println(run2(SC(), 4, 5)); println(run2(JI(), 4)); println(run2(By(IC()), 8)); println(IC().all(1, 2, 3)); println(IC().opt(4)); println(IC().opt(null, 5, 6)); println(SC().opt("q", 1, 1)); println(SC().two(1, "x"))
    val e: E<String> = SE(); println(e.el("a", "bcd")); println(e.el()); println(e.mid("a", "b", k = 4)); val a = arrayOf("p", "qq"); println(e.el(*a)); println(e.el("x", *a)); println(SE().mid(*a, k = 1)); println(SE().el(*a, "zz"))
    val n: E<Int?> = NE(); println(n.el(1, null, null)); println(n.mid(null, 2, k = 3)); println(NE().el(null))
    println(DE().el(Dog("a"))); println((DE() as E<Dog>).mid(Dog("a"), Dog("b"), k = 0)); println(LE<Int>().el(listOf(1), listOf(2, 3))); println(LE<Int>().mid(listOf(1), listOf(2, 3), k = 1)); println(KE<Int>().el(1, 2)); println(KE<String>().mid("u", "v", k = 1)); val ke: E<Int> = KE(); println(ke.el(3, 4, 5))
    val b: B<Int> = IB2(); println(b.pick("a")); println(b.def("a", "b")); println(IB().def()); val g = intArrayOf(1, 2); println(b.grow(*g)); println(g[0])
}
