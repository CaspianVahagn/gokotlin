// P-851: several constructors that run one initializer with an object: a generic class with members `init` and `Init2`, an open class, an exception, a nested class, `by lazy`
interface R { fun read(): Int }
class Gen<T> {
    val v: T
    val x: () -> ArrayList<T>
    init { val s = 3; val l = ArrayList<T>(); val r = object : R { override fun read() = s + l.size }; x = { println(r.read()); l } }
    constructor(v: T) { this.v = v; add(v) }
    constructor(v: T, n: Int) { this.v = v; add(v); init(n) }
    fun add(v: T) { x().add(v) }
    fun init(n: Int) { println("user init $n") }
    fun Init2() = 5
}
open class Base {
    val a: R
    open fun n() = 1
    init { val s = 10; a = object : R { override fun read() = s + n() } }
    constructor(x: Int) { println("b$x ${a.read()}") }
    constructor(x: String) { println("b$x ${a.read()}") }
}
class Derived : Base {
    val k = 5
    val b: R
    init { val s = 20; b = object : R { override fun read() = s + n() } }
    override fun n() = k
    constructor() : super(1) { println("d ${b.read()}") }
    constructor(q: String) : super(q) { println("d$q ${b.read()}") }
}
class Boom : RuntimeException {
    val r: R
    init { val s = 7; r = object : R { override fun read() = s } }
    constructor(m: String) : super(m)
    constructor(n: Int) : super("n$n")
}
class Outer(val o: Int) {
    class Nest {
        val rs = ArrayList<R>()
        init { listOf(1, 2).forEach { rs.add(object : R { override fun read() = it }) } }
        init { for ((k, v) in mapOf(1 to 2)) { var n = 0; rs.add(object : R { override fun read() = k + v + n }); n = 100 } }
        constructor(m: String)
        constructor(n: Int)
    }
}
class ByDel : R {
    private val d: R by lazy { val s = 9; object : R { override fun read() = s } }
    constructor(m: String)
    constructor(n: Int)
    override fun read() = d.read()
}
fun main() {
    val g = Gen(1); println(g.x()); val h = Gen("a", 2); println(h.x()); println(h.Init2())
    Base(1); Base("z"); Derived(); Derived("w")
    println("${Boom("m").r.read()} ${Boom(3).r.read()} ${Boom(3).message}")
    println("${Outer.Nest("m").rs.map { it.read() }} ${Outer.Nest(1).rs.map { it.read() }}")
    println("${ByDel("m").read()} ${ByDel(1).read()}")
}
