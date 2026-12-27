// P-710: the collector of a flow body in a function value or in an object, and an exception of `emit` that is caught there or around it
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class Boom : Exception("boom")
suspend fun show(name: String, f: Flow<Int>) {
    println("-- $name")
    try { println(f.map { println("map $it"); it }.first()) } catch (e: Exception) { println("threw ${e is IllegalStateException}") }
    try { f.collect { println("got $it"); if (it == 1) throw Boom() } } catch (e: Exception) { println("threw ${e is IllegalStateException}") }
}

// function values
fun make(f: suspend FlowCollector<Int>.() -> Unit) = flow { f(); emit(2) }
fun make2(f: suspend FlowCollector<Int>.(Int) -> Unit) = flow { f(1); f(2) }
fun make3(f: suspend (suspend () -> Unit) -> Unit) = flow { f { emit(1) }; emit(2) }
class Holder(val f: suspend FlowCollector<Int>.() -> Unit) { fun all() = flow { f(this); emit(2) } }

// objects
interface Sink { suspend fun put(v: Int) }
class Plain(private val c: FlowCollector<Int>) : Sink { override suspend fun put(v: Int) { c.emit(v) } }
class Calls(private val e: suspend (Int) -> Unit) : Sink { override suspend fun put(v: Int) { e(v) } }
class Deep(private val s: Sink) { suspend fun go(v: Int) { s.put(v) } }
suspend fun quietly(s: Sink, v: Int) { try { s.put(v) } catch (e: Exception) { println("quietly ${e is IllegalStateException}") } }
suspend fun deep(s: Sink, v: Int) { quietly(s, v) }

fun main() = runBlocking<Unit> {
    show("value", make { try { emit(1) } catch (e: Exception) { println("c") } })
    show("value plain", make { emit(1) })
    show("value 2", make2 { v -> try { emit(v) } catch (e: Exception) { println("c ${e is IllegalStateException}") } })
    show("value 3", make3 { b -> try { b() } catch (e: Exception) { println("c") } })
    show("holder", Holder { try { emit(1) } catch (e: Exception) { println("c") } }.all())
    show("around", flow { val s = Plain(this); try { s.put(1) } catch (e: Exception) { println("c") }; s.put(2) })
    show("lambda", flow { val s = Calls { emit(it) }; try { s.put(1) } catch (e: Exception) { println("c") }; s.put(2) })
    show("in function", flow { val s = Plain(this); quietly(s, 1); s.put(2) })
    show("anonymous", flow { val s = object : Sink { override suspend fun put(v: Int) { emit(v) } }; deep(s, 1); deep(s, 2) })
    show("deep", flow { val d = Deep(Plain(this)); try { d.go(1) } catch (e: Exception) { println("c") }; d.go(2) })
    show("no object", flow { emit(1); emit(2) })
}
