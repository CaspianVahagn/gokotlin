// P-505: which exceptions a `catch`, `use` and `runCatching` around a `yield` see when the consumer, a coroutine or the stop of a `Flow` ends the sequence; names `yield`, `away` and `emit` of the program. `fin` runs at an early stop, unlike on the JVM.
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList

class R(val n: String) : Closeable { override fun close() {} }
fun yield(s: String) = println("top $s")
private fun yield(a: Int, b: Int) = println("top ${a + b}")
suspend fun SequenceScope<Int>.f(yield: Int) { yield(yield); this.yield(yield + 1); listOf(yield).forEach { yield(it + 2) } }
suspend fun SequenceScope<Int>.away(away: Int, emit: Int) { try { yield(away); yield(emit) } catch (e: Exception) { println("WRONG"); yield(away + emit) } }
class HasYield { fun yield(d: Double) = println("member $d"); val s = sequence { yield(1); this@HasYield.yield(2.5) } }
fun boom(s: String): Nothing = throw IllegalStateException(s)
inline fun <T> guard(d: T, f: () -> T): T = try { f() } catch (e: IllegalStateException) { println("guard ${e.message}"); d }
fun <T> consume(name: String, s: Sequence<T>) {
    for (k in 1..5) {
        val seen = mutableListOf<T>()
        try { for (x in s) { seen.add(x); if (seen.size == k) throw IllegalStateException("consumer") }; println("$name $k $seen") } catch (e: IllegalStateException) { println("$name $k $seen ${e.message}") }
        try { println("$name take ${s.take(k).toList()}") } catch (e: Exception) { println("$name take ${e.message}") }
    }
}
fun main() {
    consume("receiver try", sequence { (try { yield(1); R("a") } catch (e: IllegalStateException) { println("WRONG"); R("b") }).use { yield(2); println(it.n) } })
    consume("receiver try own", sequence { (try { yield(1); boom("o") } catch (e: IllegalStateException) { yield(9); R("b") }).use { yield(2); println(it.n) } })
    consume("use in try", sequence { try { R("a").use { yield(1); yield(2); boom("in use") } } catch (e: IllegalStateException) { println("caught ${e.message}"); yield(3) } })
    consume("try in use", sequence { R("a").use { try { yield(1); boom("own") } catch (e: IllegalStateException) { println("in ${e.message}"); yield(2) }; yield(3) } })
    consume("guard", sequence { val a = guard(0) { yield(1); 5 }; yield(a); val b = guard(7) { yield(2); boom("x") }; yield(b); yield(guard(1) { guard(2) { boom("y") } }) })
    consume("guard arg", sequence { println(listOf(guard(0) { yield(1); 5 }, guard(3) { boom("z") }, guard(4) { yield(4); 8 })) })
    consume("finally value", sequence { val x = try { yield(1); 3 } finally { println("fin") }; yield(x) }.map { it }.take(2))
    consume("catch in catch", sequence { try { boom("1") } catch (e: IllegalStateException) { try { yield(1); boom("2") } catch (e: IllegalStateException) { println(e.message); yield(2) } } })
    consume("names", sequence { f(3); away(10, 20) }); consume("member", HasYield().s)
    consume("top", sequence { yield("s"); yield(1, 2); yield(5) })
    consume("nested consumer", sequence { val inner = sequence { try { yield(1); yield(2) } catch (e: IllegalStateException) { println("WRONG inner") } }; try { for (x in inner) { if (x == 2) boom("mid"); yield(x) } } catch (e: IllegalStateException) { println("mid ${e.message}"); yield(8) } })
    consume("helper block", sequence { suspend fun SequenceScope<Int>.safe(b: suspend SequenceScope<Int>.() -> Unit) { try { b() } catch (e: IllegalStateException) { println("safe ${e.message}"); yield(-1) } }; safe { yield(1); boom("b") }; safe { yield(2) } })
    consume("loop", sequence { var i = 0; while (true) { try { i++; if (i == 3) continue; if (i == 5) break; yield(i); if (i == 2) boom("two") } catch (e: IllegalStateException) { println("c ${e.message}"); if (i > 3) return@sequence } } })
    consume("runCatching", sequence { val r = 1.runCatching { yield(this); boom("rc") }; println(r.exceptionOrNull()?.message); val q = 2.runCatching { yield(this); "ok" }; println(q.getOrNull()) })
    println(sequence { try { yield(1); boom("a") } catch (e: IllegalStateException) { yield(2) } }.zip(sequence { try { yield("x"); yield("y"); yield("z") } catch (e: Exception) { println("WRONG") } }).toList())
    runBlocking {
        val s = sequence { try { yield(1); yield(2); yield(3) } catch (e: Throwable) { println("WRONG $e") } }
        println(flow { for (x in s) emit(x) }.take(2).toList())
        val u = sequence { R("u").use { yield(1); yield(2) } }
        println(flow { for (x in u) emit(x) }.take(1).toList())
        println(withTimeoutOrNull(20) { for (x in sequence { try { var i = 0; while (true) yield(i++) } catch (e: Throwable) { println("WRONG timeout") } }) delay(1); 1 })
        val started = Channel<Unit>()
        val j = launch { for (x in s) { println("in job $x"); started.send(Unit); delay(60_000) } }; started.receive(); j.cancel(); j.join(); println("cancelled")
    }
    println(try { sequence { yield(1); yield(2) }.map { if (it == 2) boom("map") else it }.toList() } catch (e: IllegalStateException) { e.message })
}
