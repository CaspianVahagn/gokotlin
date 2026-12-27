// P-696: classes and objects that fill in `Unit` for a type parameter of an interface or a base class. The output is JVM Kotlin's.
interface Cmd<T> { fun exec(): T }
class C : Cmd<Unit> { override fun exec() { println("c") } }
object O : Cmd<Unit> { override fun exec() { println("O") } }
interface H<T> { fun on(f: () -> T) }
class I : H<Unit> { override fun on(f: () -> Unit) { f() } }
abstract class Tmpl<T> {
    abstract fun make(): T
    open fun dflt(x: T): T = x
    fun run(x: T): T { make(); return dflt(x) }
}
class U : Tmpl<Unit>() { override fun make() { println("make") }; override fun dflt(x: Unit) { println("dflt $x") } }
class R : Tmpl<Unit>() { override fun make() = println("R make") }
open class B { open fun exec() { println("B") } }
class D : B(), Cmd<Unit>
open class E : Cmd<Unit> { override fun exec() { println("E") } }
class F : E() { override fun exec() { println("F"); super.exec(); return } }
interface Two<K, V> { fun k(): K; fun v(): V }
class W : Two<Int, Unit> { override fun k() = 1; override fun v() { println("v") } }
interface Named : Cmd<Unit> { override fun exec() { println("named") } }
class N : Named
class Del(c: Cmd<Unit>) : Cmd<Unit> by c
interface Runner { fun go() }
interface G<T> { fun go(): T }
class Both : Runner, G<Unit> { override fun go() { println("both") } }
class Early : Cmd<Unit> { var n = 0; override fun exec() { if (n++ > 0) return; println("early") } }
class Other { fun exec() { println("other") } }

fun <T> use(c: Cmd<T>): T = c.exec()
fun useH(h: H<Unit>) { h.on { println("on") }; val k = { println("kk") }; h.on(k) }
fun caller(c: C) = c.exec()
fun caller2(c: Cmd<Unit>): Unit { return c.exec() }
fun useT(t: Tmpl<Unit>) { t.run(Unit); t.dflt(Unit) }

fun main() {
    val c: Cmd<Unit> = C()
    c.exec()
    C().exec()
    caller(C())
    caller2(c)
    use(c)
    val u = c.exec()
    println(u)
    println(C().exec())
    val o = object : Cmd<Unit> { override fun exec() { println("o") } }
    use(o); o.exec()
    use(O); O.exec()
    useH(I())
    I().on { println("direct") }
    val k = { println("k2") }
    I().on(k)
    useT(U()); useT(R())
    U().dflt(Unit)
    use(D()); D().exec()
    use(F()); E().exec()
    val w: Two<Int, Unit> = W()
    println(w.k()); w.v(); W().v()
    use(N()); N().exec()
    use(Del(C())); Del(C()).exec()
    val both = Both()
    both.go(); val r: Runner = both; r.go(); val g: G<Unit> = both; g.go()
    val early = Early(); early.exec(); use(early)
    Other().exec()
    listOf<Cmd<Unit>>(C(), O).forEach { it.exec() }
}
