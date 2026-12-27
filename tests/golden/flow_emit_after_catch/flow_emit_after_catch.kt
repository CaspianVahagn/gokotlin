// P-710: a flow body that goes on after an exception of `emit`: the next `emit` throws before an operator in between or the collector gets the element.
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class Boom(m: String) : Exception(m)

fun swallow() = flow { try { emit(1) } catch (e: Exception) { println("caught ${e.message}") }; emit(2); println("end") }
fun loop() = flow { for (i in 1..4) try { emit(i) } catch (e: Exception) { println("$i caught ${text(e)}") } }
fun inCatch() = flow { try { emit(1) } catch (e: Boom) { emit(-1) } }
fun inFinally() = flow { try { emit(1) } finally { println("finally"); emit(9) } }
fun leaves() = flow { for (i in 1..3) { try { emit(i) } finally { if (i < 3) continue } } }
fun result() = flow { val r = runCatching { emit(1) }; println(r.isFailure); emit(2) }

// the `emit` in a function that the body calls
suspend fun FlowCollector<Int>.quiet(v: Int) { try { emit(v) } catch (e: Exception) { println("quiet ${text(e)}") } }
suspend fun FlowCollector<Int>.plain(v: Int) { emit(v) }
suspend fun FlowCollector<Int>.twice(v: Int) { quiet(v); quiet(v + 1) }
suspend fun by(c: FlowCollector<Int>, v: Int) { c.quiet(v) }
suspend fun guard(block: suspend () -> Unit) { try { block() } catch (e: Exception) { println("guard ${text(e)}") } }
fun viaFunction() = flow { quiet(1); plain(2) }
fun aroundFunction() = flow { try { plain(1) } catch (e: Exception) { println("around ${text(e)}") }; plain(2) }
fun viaTwice() = flow { twice(1) }
fun viaParameter() = flow { by(this, 1); emit(2) }
fun viaBlock() = flow { guard { emit(1) }; emit(2) }
fun viaLocal() = flow { suspend fun one(v: Int) { try { emit(v) } catch (e: Exception) { println("local ${text(e)}") } }; one(1); one(2) }
fun recursive() = flow { down(3) }
suspend fun FlowCollector<Int>.down(n: Int) { if (n == 0) return; try { emit(n) } catch (e: Exception) { println("down ${text(e)}") }; down(n - 1) }
abstract class Source { abstract suspend fun FlowCollector<Int>.make(); fun all() = flow { make(); emit(7) } }
class Quiet : Source() { override suspend fun FlowCollector<Int>.make() { quiet(1) } }
class Loud : Source() { override suspend fun FlowCollector<Int>.make() { emit(1) } }

// the elements of another flow
fun collects() = flow { try { flowOfTwo().collect { emit(it) } } catch (e: Exception) { println("collect ${text(e)}") }; emit(5) }
fun flowOfTwo() = flow { emit(1); emit(2) }
fun transformed() = flowOfTwo().transform { v -> try { emit(v) } catch (e: Exception) { println("transform ${text(e)}") } }

// nothing to refuse: the exception ends the body, or no `emit` follows
fun logged() = flow { try { emit(1); emit(2) } catch (e: Exception) { println("logged ${text(e)}"); throw e } }
fun last() = flow { emit(1); try { emit(2) } catch (e: Exception) { println("last ${text(e)}") } }
fun tidy() = flow { try { emit(1); emit(2) } finally { println("tidy") } }

fun text(e: Throwable): String = (e.message ?: "").lines().joinToString(" | ") { it.trim() }.replace(Regex("""\S*?(\w+): """), "$1: ")

suspend fun <T> show(name: String, f: suspend () -> T) {
    println("-- $name")
    try { println("= ${f()}") } catch (e: Exception) { println("threw ${e is IllegalStateException} ${e is CancellationException} ${text(e)}") }
}

fun main() = runBlocking<Unit> {
    val flows = listOf(
        "swallow" to swallow(), "loop" to loop(), "inCatch" to inCatch(), "inFinally" to inFinally(), "leaves" to leaves(), "result" to result(), "viaFunction" to viaFunction(),
        "aroundFunction" to aroundFunction(), "viaTwice" to viaTwice(), "viaParameter" to viaParameter(), "viaBlock" to viaBlock(), "viaLocal" to viaLocal(), "recursive" to recursive(),
        "quiet" to Quiet().all(), "loud" to Loud().all(), "collects" to collects(), "transformed" to transformed(), "logged" to logged(), "last" to last(), "tidy" to tidy(),
    )
    for ((name, f) in flows) {
        show("$name collect") { f.collect { println("got $it") } }
        show("$name first") { f.map { println("map $it"); it * 10 }.first() }
        show("$name take") { f.filter { println("filter $it"); true }.take(1).toList() }
        show("$name throws") { f.onEach { println("each $it") }.collect { throw Boom("boom $it") } }
    }
}
