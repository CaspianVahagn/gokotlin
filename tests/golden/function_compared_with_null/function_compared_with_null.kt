// P-667: a function value, or another value that is never null, compared with null: a constant, also when that is the variable's only use.

fun top(x: Int) = x
class C(val k: Int) { fun m(x: Int) = x + k }
class D
fun mk(): C { println("mk"); return C(3) }
fun mkf(): (Int) -> Int { println("mkf"); return { it + 1 } }
val g = ::top
val gl = { x: Int -> x }
fun <T> isNull(x: T) = x == null
inline fun <T> isNullI(x: T) = x == null
fun par(f: (Int) -> Int) = f == null
fun parn(f: ((Int) -> Int)?) = f == null
fun main() {
    val a = ::top
    println(a == null)
    val b = { x: Int -> x + 1 }
    println(b != null)
    val c = C(2)::m
    println(c == null)
    val d = mk()::m
    println(null != d)
    val e: (Int) -> Int = mkf()
    println(e == null)
    val f: Any = D()
    println(f == null)
    val h = D()
    println(h == null)
    var i = ::top
    println(i == null)
    val j = ::D
    println(null == j)
    val k = 5
    println(k == null)
    val l = "s"
    println(l == null)
    val m = 5L
    if (m == null) println("no") else println("yes")
    val n = fun(x: Int): Int = x
    if (n != null) println("n")
    val o = C::m
    println(o == null)
    val p = C::k
    println(p == null)
    val q = ::g
    println(q == null)
    println(g == null); println(gl != null)
    println(par(::top)); println(par { it }); println(parn(null)); println(parn { it })
    println(::top == null)
    println({ x: Int -> x } == null)
    println(mkf() == null)
    println(mk()::m != null)
    val r = ::top
    println(r === null)
    val s: (() -> Unit)? = null
    println(s == null)
    val t = { println("x") }
    println(t == null)
    val u = ::top
    val v = u
    println(v == null)
    val w = ::top
    val x = w == null
    val y = ::top
    println(y?.invoke(3))
    val z = ::top
    println((z ?: ::top)(4))
    val aa = ::top
    aa == null
    val bb = 'c'
    println(bb == null)
    val cc = listOf(1)
    println(cc == null)
    val dd = 1.5
    println(dd == null)
    val ee = true
    println(ee == null)
    val gg = 1 to 2
    println(gg == null)
    println(isNull(::top)); println(isNullI(::top))
    val hh = ::top
    println(isNullI(hh))
}
