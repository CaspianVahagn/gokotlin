// P-859: `lazy { object : R { .. } }` in public and private properties, at top level, in locals and as an argument
interface R { fun read(): Int }
interface S { fun s(): String }
open class Base(val k: Int) { open fun f() = k }
class U(val a: Int) {
    val t = lazy { object : R { override fun read() = a } }
    private val pt = lazy { object : R { override fun read() = a + 1; val extra = 5 } }
    val byT by lazy { object : R { override fun read() = a + 2 } }
    private val byP by lazy { object : R { override fun read() = a + 3; val extra = 6 } }
    private val two = lazy { object : R, S { override fun read() = 1; override fun s() = "two" } }
    val b = lazy { object : Base(a) { override fun f() = k * 2 } }
    fun go() { println(pt.value.read()); println(pt.value.extra); println(byP.read()); println(byP.extra); println(two.value.s() + two.value.read()); println(b.value.f()) }
}
val top = lazy { object : R { override fun read() = 10 } }
private val ptop = lazy { object : R { override fun read() = 11; val e = 12 } }
val topBy by lazy { object : R { override fun read() = 13 } }
private val ptopBy by lazy { object : R { override fun read() = 14; val e = 15 } }
fun take(l: Lazy<R>) = println(l.value.read())
fun main() {
    val u = U(3)
    println(u.t.value.read()); println(u.byT.read()); u.go()
    println(top.value.read()); println(ptop.value.read()); println(ptop.value.e); println(topBy.read()); println(ptopBy.read()); println(ptopBy.e)
    val loc = lazy { object : R { override fun read() = 20; val e = 21 } }
    println(loc.value.read()); println(loc.value.e)
    val ty: Lazy<R> = lazy { object : R { override fun read() = 24 } }
    println(ty.value.read())
    val ex = lazy<R> { object : R { override fun read() = 25 } }
    println(ex.value.read())
    take(lazy { object : R { override fun read() = 26 } })
    take(u.t)
    take(top)
}
