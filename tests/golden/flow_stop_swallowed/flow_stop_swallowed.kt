// P-702: a flow body whose `catch` or `finally` runs for the stop of `first()` and `take(n)`: the exception is a CancellationException, an element emitted after it reaches no collector.
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
fun sw() = flow { for (i in 1..4) try { emit(i) } catch (e: Exception) { println("swallowed ${e is CancellationException} ${e is IllegalStateException} ${e.message?.lines()?.first()?.trim()}") } ; println("body end") }
fun swT() = flow { for (i in 1..4) try { emit(i) } catch (e: Throwable) { println("swallowed ${e is CancellationException}") } ; println("body end") }
fun swC() = flow { for (i in 1..4) try { emit(i) } catch (e: CancellationException) { println("cancel ${e.message}") } ; println("body end") }
fun re() = flow { for (i in 1..4) try { emit(i) } catch (e: CancellationException) { println("cancel ${e.message}"); throw e } finally { println("fin $i") } ; println("body end") }
fun rt() = flow { for (i in 1..4) try { emit(i) } catch (e: RuntimeException) { println("rt ${e.message}"); throw e } ; println("body end") }
fun fin() = flow { try { emit(1); emit(2) } finally { println("fin"); emit(9); println("after 9") } }
fun once() = flow { try { emit(1) } catch (e: Exception) { println("once ${e.message}") }; println("done once") }
fun wrap() = flow { try { emit(1) } catch (e: Exception) { throw IllegalArgumentException("wrapped", e) } }
suspend fun <T> show(name: String, f: suspend () -> T) {
    println("-- $name")
    try { println("$name = ${f()}") } catch (e: Exception) { println("$name threw ${e is IllegalStateException} ${e is CancellationException} ${e.message?.lines()?.first()?.trim()} cause ${e.cause?.message}") }
}
class Boom : Exception("boom")
fun main() = runBlocking<Unit> {
    show("sw") { sw().first() }
    show("swT") { swT().first() }
    show("swC") { swC().first() }
    show("re") { re().first() }
    show("rt") { rt().first() }
    show("fin") { fin().first() }
    show("once") { once().first() }
    show("wrap") { wrap().first() }
    show("sw drop") { sw().drop(1).first() }
    show("sw take") { sw().take(2).toList() }
    show("swT take") { swT().take(1).toList() }
    show("swC take") { swC().take(2).toList() }
    show("re take") { re().take(2).toList() }
    show("fin take") { fin().take(1).toList() }
    show("fin take2") { fin().take(2).toList() }
    show("take first") { sw().take(3).first() }
    show("take take") { sw().take(3).take(1).toList() }
    show("nested") { flow { sw().collect { emit(it * 2) } }.first() }
    show("nested catch") { flow { try { re().collect { emit(it * 2) } } catch (e: Exception) { println("outer ${e.message}") } }.first() }
    show("collector swC") { var n = 0; swC().collect { n += it; if (it == 2) throw Boom() }; n }
    show("first twice") { val f = sw(); f.first() + f.first() }
    show("in scope") { coroutineScope { val a = async { sw().first() }; a.await() } }
    
    show("first in body") { flow { emit(once().first()); println("not first") }.first() }
}
