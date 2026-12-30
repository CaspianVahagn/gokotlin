// P-851: constructors that all run the initializers of a class: an object that captures a local of them is one class
interface R { fun read(): Int; fun add(n: Int) {} }
class A {
    val x: R
    val tag: String
    init { val s = 10; x = object : R { override fun read() = s } }
    val y: R
    init { val s = 20; y = object : R { override fun read() = s } }
    constructor(a: Int) { val s = a; tag = "i$s" }
    constructor(b: String) { val s = b; tag = "s$s" }
}
class B {
    val x: R
    var k = 0
    init { var s = 10; x = object : R { override fun read() = s; override fun add(n: Int) { s += n; k += n } }; s++ }
    val y: R
    init { var s = 20; y = object : R { override fun read() = s; override fun add(n: Int) { s += n; k += n } }; s++ }
    constructor(a: Int) { x.add(a) }
    constructor(b: String) { y.add(b.length) }
}
class C {
    private val p = run { var s = 3; s++; object { val q = s; fun next() = ++s } }
    val f: () -> R = { val s = 4; object : R { override fun read() = s } }
    constructor(a: Int) { p.next(); println("c$a") }
    constructor(b: String) { println("c$b") }
    fun show() = "${p.q} ${p.next()} ${f().read()}"
}
class S(val a: Int) {
    val r: R
    constructor(t: String) : this(t.length) { val s = a * 2; q = object : R { override fun read() = s } }
    constructor(t: String, u: Int) : this(t.length + u) { val s = a * 3; q = object : R { override fun read() = s } }
    var q: R? = null
    init { val s = a + 1; r = object : R { override fun read() = s } }
}
open class O(val a: Int) {
    val x: R
    init { val s = a + 1; x = object : R { override fun read() = s + a } }
    val y: R
    init { val s = a + 2; y = object : R { override fun read() = s + a } }
}
class P(b: Int) : O(b + 1) {
    val z: R
    init { val s = b + 5; z = object : R { override fun read() = s + a } }
    val w: R
    init { val s = b + 6; w = object : R { override fun read() = s + a } }
}
class T<X>(val a: X) {
    val x: () -> X
    val l: List<X>
    init { val s = a; val o = object : Comparator<X> { override fun compare(p: X, q: X) = if (p == s) 1 else 0 }; x = { s }; l = listOf(s); println(o.compare(a, a)) }
    init { val s = 3; val o = object : Comparator<X> { override fun compare(p: X, q: X) = if (p == a) s else 0 }; println(o.compare(a, a)) }
}
val log = ArrayList<R>()
val log2 = ArrayList<R>()
enum class E1 {
    P(1), Q("ab"), W(3);
    val x: R = run { object : R { override fun read() = ordinal } }
    init { val s = 1; log.add(object : R { override fun read() = s + ordinal }) }
    init { val s = 2; log.add(object : R { override fun read() = s + ordinal }) }
    constructor(a: Int) { val s = a * 10; log.add(object : R { override fun read() = s + a }) }
    constructor(b: String) { val s = b; log.add(object : R { override fun read() = s.length + b.length }) }
}
enum class E2 {
    P(1), Q("ab"), W(3);
    init { var s = 1; log2.add(object : R { override fun read() = s + ordinal }); s++ }
    init { var s = 5; log2.add(object : R { override fun read() = s + ordinal }); s++ }
    constructor(a: Int) { log2.add(object : R { override fun read() = a }) }
    constructor(b: String) { var s = 50; log2.add(object : R { override fun read() = b.length + s }); s++ }
}
fun main() {
    for (a in listOf(A(1), A("q"))) println("A ${a.x.read()} ${a.y.read()} ${a.tag}")
    for (b in listOf(B(1), B("qqq"))) { b.x.add(100); println("B ${b.x.read()} ${b.y.read()} ${b.k}") }
    println("C ${C(1).show()} ${C("z").show()}")
    val s = S("abc"); println("S ${s.r.read()} ${s.q?.read()} ${S("abc", 1).q?.read()}")
    val p = P(1); println("P ${p.x.read()} ${p.y.read()} ${p.z.read()} ${p.w.read()}")
    println("T ${T("k").x()} ${T("k").l}")
    for (e in E1.entries) println("$e ${e.x.read()}")
    println(log.map { it.read() })
    for (e in E2.entries) println("$e")
    println(log2.map { it.read() })
}
