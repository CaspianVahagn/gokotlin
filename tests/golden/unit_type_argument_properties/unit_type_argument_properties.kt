// P-696: suspend members and function properties of `P<Unit>`. The output is JVM Kotlin's.
import kotlinx.coroutines.*
interface Cmd<T> { suspend fun exec(): T }
class C : Cmd<Unit> { override suspend fun exec() { delay(1); println("c") } }
interface P<T> { val f: () -> T }
class PU : P<Unit> { override val f: () -> Unit = { println("f") } }
suspend fun <T> go(c: Cmd<T>): T = c.exec()
fun main() = runBlocking {
    val c: Cmd<Unit> = C()
    c.exec(); go(c); C().exec()
    val p: P<Unit> = PU()
    p.f()
    extra()
}
class PC(override val f: () -> Unit) : P<Unit> { fun direct() { f() ; runIt(f) } }
object PO : P<Unit> { override var f: () -> Unit = { println("po") } }
class PG : P<Unit> { override val f: () -> Unit get() = { println("pg") } }
fun runIt(f: () -> Unit) = f()
fun extra() {
    val g = { println("g") }
    val c = PC(g); c.f(); c.direct(); runIt(c.f)
    val p: P<Unit> = c; p.f()
    PO.f(); PO.f = g; PO.f(); runIt(PO.f)
    val q: P<Unit> = PG(); q.f(); runIt(PG().f)
    runIt(PU().f)
}
