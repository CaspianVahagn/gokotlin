// P-851: an object that captures a local of an `init` block or of a property initializer gets the variable of its own block, whatever name that has in Go
interface R { fun read(): Int
    fun add(n: Int) {} }
// three blocks, val
class A(val a: Int) {
    val x: R
    init { val s = a + 1; x = object : R { override fun read() = s } }
    val y: R
    init { val s = a + 2; y = object : R { override fun read() = s } }
    val z: R
    init { val s = a + 3; z = object : R { override fun read() = s } }
}
// var shared, changed after
class B(val a: Int) {
    val x: R
    init { var s = a + 1; x = object : R { override fun read() = s; override fun add(n: Int) { s += n } }; s += 100 }
    val y: R
    init { var s = a + 2; y = object : R { override fun read() = s; override fun add(n: Int) { s += n } }; s += 1000 }
}
// local function
class C(val a: Int) {
    val x: R
    init { fun f() = a + 1
        x = object : R { override fun read() = f() } }
    val y: R
    init { fun f() = a + 2
        y = object : R { override fun read() = f() } }
}
// nested objects
class D(val a: Int) {
    val x: R
    init { val s = a + 1; x = object : R { val i = object : R { override fun read() = s }; override fun read() = i.read() * 10 } }
    val y: R
    init { val s = a + 2; y = object : R { val i = object : R { override fun read() = s }; override fun read() = i.read() * 10 + s } }
}
// property initializers with run
class E(val a: Int) {
    val x: R = run { val s = a + 1; object : R { override fun read() = s } }
    val y: R = run { val s = a + 2; object : R { override fun read() = s } }
    val f: () -> R = { val s = a + 3; object : R { override fun read() = s } }
    val g: () -> R = { val s = a + 4; object : R { override fun read() = s } }
}
// parameter with the same name
class F(s: Int) {
    val x: R
    init { val s = s + 1; x = object : R { override fun read() = s } }
    val y: R = object : R { override fun read() = s }
    val z: R
    init { val s = s + 2; z = object : R { override fun read() = s } }
}
// loops
class G(val a: Int) {
    val xs = ArrayList<R>()
    init { for (s in 1..2) xs.add(object : R { override fun read() = s + a }) }
    init { for (s in 5..6) { val t = s * 2; xs.add(object : R { override fun read() = t + s }) } }
    init { val s = 50; val t = 7; xs.add(object : R { override fun read() = t + s }) }
    init { for (s in listOf(8, 9)) { val t = s * 3; xs.add(object : R { override fun read() = t + s }) } }
}
// lambda in object
class H(val a: Int) {
    val x: R
    init { val s = a + 1; x = object : R { val l = { s }; override fun read() = l() } }
    val y: R
    init { val s = a + 2; y = object : R { val l = { s }; override fun read() = l() } }
}
// lateinit and names that are escaped in Go
class I(val a: Int) {
    val x: R
    init { val len = a + 1; val type = a + 2; val fmt = 7; x = object : R { override fun read() = len * 100 + type * 10 + fmt } }
    val y: R
    init { val len = a + 3; val type = a + 4; val fmt = 9; y = object : R { override fun read() = len * 100 + type * 10 + fmt }; println("fmt $fmt") }
}
class K {
    companion object {
        val x: R
        init { val s = 1; x = object : R { override fun read() = s } }
        val y: R
        init { val s = 2; y = object : R { override fun read() = s } }
        val z: R = run { val s = 3; object : R { override fun read() = s } }
        val w: R = run { val s = 4; object : R { override fun read() = s } }
    }
}
object Single {
    val x: R
    init { val s = 11; x = object : R { override fun read() = s } }
    val y: R
    init { var s = 12; y = object : R { override fun read() = s }; s++ }
}
val topA: R = run { val s = 21; object : R { override fun read() = s } }
val topB: R = run { val s = 22; object : R { override fun read() = s } }
// a local class that captures nothing
class LocalClass(val a: Int) {
    val x: R
    init { val s = a + 1; class First(val n: Int) : R { override fun read() = n }; x = First(s) }
    val y: R
    init { val s = a + 2; class Second(val n: Int) : R { override fun read() = n }; y = Second(s) }
}

fun main() {
    val l = LocalClass(1); println("L ${l.x.read()} ${l.y.read()}")
    val a = A(1); println("A ${a.x.read()} ${a.y.read()} ${a.z.read()}")
    val b = B(1); b.x.add(5); b.y.add(6); println("B ${b.x.read()} ${b.y.read()}")
    val c = C(1); println("C ${c.x.read()} ${c.y.read()}")
    val d = D(1); println("D ${d.x.read()} ${d.y.read()}")
    val e = E(1); println("E ${e.x.read()} ${e.y.read()} ${e.f().read()} ${e.g().read()}")
    val f = F(1); println("F ${f.x.read()} ${f.y.read()} ${f.z.read()}")
    println("G ${G(1).xs.map { it.read() }}")
    val h = H(1); println("H ${h.x.read()} ${h.y.read()}")
    val i = I(1); println("I ${i.x.read()} ${i.y.read()}")
    println("${K.x.read()} ${K.y.read()} ${K.z.read()} ${K.w.read()}")
    println("${Single.x.read()} ${Single.y.read()}")
    println("${topA.read()} ${topB.read()}")
}
