// P-696: parameters and results with `() -> T` overridden with `() -> Unit`, references to such members. The output is JVM Kotlin's.
interface Cmd<T> { fun exec(): T }
class C : Cmd<Unit> {
    override fun exec() { println("c") }
    fun twice() { exec(); return exec() }
    fun other(): Unit = exec()
}
class X : Cmd<Unit> { override fun exec() = println("x") }
class Y : Cmd<Unit> { override fun exec() = Unit }
class Z(val n: Int) : Cmd<Unit> {
    override fun exec() { if (n > 0) { try { println("z $n"); return } finally { println("fin") } }; listOf(1).forEach { println(it) } }
}
class Gen<T>(val x: T) : Cmd<T> { override fun exec(): T = x }
interface M<T> { fun make(): () -> T; fun take(f: (Int) -> T) }
class MU : M<Unit> {
    override fun make(): () -> Unit = { println("made") }
    override fun take(f: (Int) -> Unit) { f(1); run(f) }
    fun run(f: (Int) -> Unit) { f(2) }
}
interface Def<T> { fun on(x: Int, f: () -> T) : T; fun all(vararg fs: () -> T) }
class DU : Def<Unit> {
    override fun on(x: Int, f: () -> Unit) { println(x); return f() }
    override fun all(vararg fs: () -> Unit) { for (f in fs) f() }
}
suspend fun nothing() {}
fun runIt(f: () -> Unit) = f()
fun <T> useM(m: M<T>): T = m.make()()

fun main() {
    C().twice(); C().other()
    val ref: () -> Unit = C()::exec
    ref()
    runIt(C()::exec)
    runIt(X()::exec)
    listOf(C(), C()).forEach(C::exec)
    X().exec(); Y().exec(); Z(1).exec(); Z(0).exec()
    val g: Cmd<Unit> = Gen(Unit)
    g.exec(); println(Gen(5).exec())
    val m: M<Unit> = MU()
    m.make()()
    MU().make()()
    runIt(MU().make())
    useM(m)
    m.take { println("t $it") }
    MU().take { println("u $it") }
    val d: Def<Unit> = DU()
    d.on(1) { println("a") }
    DU().on(2) { println("b") }
    d.all({ println("all") }, { println("all2") })
    DU().all({ println("all3") })
    extra()
}
class Holder(val m: MU) { fun go() { val g = m.make(); runIt(g); g(); var h = m.make(); h(); h = { println("h") }; h(); val x = C(); val r = x::exec; runIt(r); r() } }
object Runner { fun start() { Holder(MU()).go(); val y = C(); val fs = listOf(y::exec); fs.forEach { it() } } }
fun extra() { Runner.start() }
