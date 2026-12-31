// P-858: an anonymous object captures a `lateinit` local: read, write, read before the first write
interface R { fun read(): Int }
interface W { fun write(v: String); fun get(): String }
class Box(val n: Int)
fun f(): R {
    lateinit var s: String
    val x = object : R { override fun read() = s.length }
    s = "abc"
    return x
}
fun writeInside(): String {
    lateinit var s: String
    val w = object : W {
        override fun write(v: String) { s = v }
        override fun get() = s
    }
    w.write("one")
    val a = s
    s = "two"
    return a + w.get()
}
fun early(): String {
    lateinit var s: String
    val r = object : R { override fun read() = s.length }
    val before = try { "" + r.read() } catch (e: UninitializedPropertyAccessException) { "early: " + e.message }
    s = "x"
    return before + " " + r.read()
}
fun nested(): String {
    lateinit var s: Box
    val r = object : R {
        override fun read(): Int {
            val g = { s.n }
            val h = { v: Int -> s = Box(v) }
            h(7)
            return g() + listOf(1, 2).map { it + s.n }.sum()
        }
    }
    val a = r.read()
    s = Box(1)
    return "$a ${s.n}"
}
fun list(): Int {
    lateinit var xs: List<Int>
    val r = object : R { override fun read() = xs.sum() }
    xs = listOf(1, 2, 3)
    return r.read()
}
fun inLambda(): Int {
    lateinit var s: String
    val mk = { object : R { override fun read() = s.length } }
    s = "four"
    return mk().read()
}
open class Base(val r: () -> Int) { open fun go() = r() }
class Holder { var cb: R? = null; fun run() = cb!!.read() }
fun <T : Any> generic(v: T, show: (T) -> String): String {
    lateinit var x: T
    val w = object { fun set(a: T) { x = a }; fun get() = show(x) }
    val e = try { w.get() } catch (e: UninitializedPropertyAccessException) { "unset" }
    w.set(v)
    return e + show(x) + w.get()
}
fun objInObj(): String {
    lateinit var s: String
    val o = object : R {
        override fun read(): Int {
            val i = object : R { override fun read(): Int { s += "!"; return s.length } }
            return i.read() + i.read()
        }
    }
    s = "a"
    return "${o.read()} $s"
}
fun superArg(): Int {
    lateinit var s: String
    val o = object : Base({ s.length }) { override fun go() = super.go() + s.length }
    s = "abc"
    return o.go()
}
fun selfRef(): Int {
    lateinit var me: R
    val h = Holder()
    me = object : R { var n = 3; override fun read(): Int = if (n-- > 0) 1 + me.read() else 0 }
    h.cb = me
    return h.run()
}
fun initBlock(): String {
    lateinit var s: String
    val o = object { val t: String; init { s = "init"; t = s + "?" }; val u = s.length }
    return s + o.t + o.u
}
fun loop(): String {
    val rs = mutableListOf<R>()
    for (i in 1..3) { lateinit var s: String; rs += object : R { override fun read() = s.length }; s = "x".repeat(i) }
    return rs.map { it.read() }.toString()
}
fun branch(c: Boolean): String {
    lateinit var s: String
    val o = object : R { override fun read(): Int { when { c -> s = "yes"; else -> {} }; return s.length } }
    return try { o.read().toString() + s } catch (e: UninitializedPropertyAccessException) { "caught ${e.message}" }
}
inline fun make(crossinline f: () -> Int): R = object : R { override fun read() = f() }
fun viaInline(): Int { lateinit var s: String; val r = make { s.length * 2 }; s = "abc"; return r.read() }
fun onlyWrite(): String { lateinit var s: String; object : R { override fun read(): Int { s = "w"; return 1 } }.read(); return s }
fun discard(): String { lateinit var s: String; val o = object : R { override fun read(): Int { s; return 1 } }; return try { "" + o.read() } catch (e: UninitializedPropertyAccessException) { "thrown" } }
fun shape(): String { lateinit var b: Base; val o = object : R { override fun read() = b.go() }; b = object : Base({ 5 }) { override fun go() = 6 }; val x = o.read(); b = Base { 5 }; return "$x ${o.read()}" }
fun fn(): Int { lateinit var f: (Int) -> Int; val o = object : R { override fun read() = f(4) }; f = { if (it == 0) 0 else 1 + f(it - 1) }; return o.read() }
class Cls(val k: Int) { fun m(): Int { lateinit var s: String; val o = object : R { override fun read() = s.length + k }; s = "z"; return o.read() } }
fun main() {
    println(generic("g") { "<$it>" }); println(generic(4) { "$it" }); println(objInObj()); println(superArg()); println(selfRef()); println(initBlock()); println(loop())
    println(branch(true)); println(branch(false)); println(viaInline()); println(onlyWrite()); println(discard()); println(shape()); println(fn()); println(Cls(2).m())
    println(f().read()); println(writeInside()); println(early()); println(nested()); println(list()); println(inLambda())
}
