// P-875: a collection of anonymous objects as a public property has the elements that the property says
interface R { fun r(): Int }
abstract class AR(val k: Int) : R
class C {
    val set = mutableSetOf(object : R { override fun r() = 1 })
    val map = mutableMapOf("a" to object : R { override fun r() = 2 })
    val arr = arrayOf(object : R { override fun r() = 3 })
    val nest = mutableListOf(mutableListOf(object : R { override fun r() = 4 }))
    val dq = ArrayDeque(listOf(object : R { override fun r() = 5 }))
    val cls = mutableListOf(object : AR(6) { override fun r() = k })
    var v = mutableListOf(object : R { override fun r() = 7 })
    val cond = if (arr.size > 0) mutableListOf(object : R { override fun r() = 8 }) else mutableListOf()
    val lz by lazy { mutableListOf(object : R { override fun r() = 9 }) }
    private val own = mutableListOf(object : R { override fun r() = 10; fun extra() = 11 })
    fun x() = own[0].extra() + own.size
    fun fn() = mutableListOf(object : R { override fun r() = 12 })
    val two = mutableListOf<R>().also { it.add(object : R { override fun r() = 13 }) }
    val any = mutableListOf(object { val z = 1 })
    val nul = mutableListOf(object : R { override fun r() = 14 }, null)
}
val topl = mutableListOf(object : R { override fun r() = 20 })
object O { val m = mutableListOf(object : R { override fun r() = 21 }) }
class CC { companion object { val m = mutableListOf(object : R { override fun r() = 22 }) } }
class One { val m = mutableListOf(object : R { override fun r() = 4 }) }
class Two(val n: Int) { val m = mutableListOf<R>(object : R { override fun r() = n }); val l = listOf(object : R { override fun r() = n + 1 }); val p = Pair(object : R { override fun r() = 7 }, 2) }
fun main() {
    two()
    val c = C()
    println(c.set.size); println(c.map["a"]?.r()); println(c.arr[0].r()); println(c.nest[0][0].r()); println(c.dq.first().r()); println(c.cls[0].r() + c.cls[0].k)
println(c.v.map { it.r() }); c.v = mutableListOf(); println(c.v.size); println(c.cond[0].r()); println(c.lz[0].r()); println(c.x()); println(c.fn()[0].r())
    println(c.two[0].r()); println(c.any.size); println(c.nul.map { it?.r() })
    println(topl.map { it.r() }); println(O.m.map { it.r() }); println(CC.m.map { it.r() })
}
fun two() { println(One().m[0].r()); println(Two(3).m.map { it.r() }); println(Two(3).l[0].r()); println(Two(3).p.first.r()); val c = Two(5); c.m.add(object : R { override fun r() = 9 }); println(c.m.map { it.r() }) }
