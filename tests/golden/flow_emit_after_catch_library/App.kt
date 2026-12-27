import kotlinx.coroutines.flow.*
import kotlinx.coroutines.runBlocking
import lib.*

class Boom : Exception("boom")

fun flowOf(s: Step): Flow<Int> = flow { with(s) { run() }; emit(2) }

fun main() = runBlocking<Unit> {
    val flows = listOf(
        "quiet" to flow { quiet(1); emit(2) }, "both" to flow { both(1) }, "guard" to flow { guard { emit(1) }; emit(2) }, "keeper" to flow { val k = Keeper(this); k.put(1); k.put(2) },
        "step" to flowOf(QuietStep()), "swallowing" to swallowing(), "plain" to flow { plain(1); plain(2) },
        "object" to flow { val p = Plain(this); try { p.put(1) } catch (e: Exception) { println("caught") }; p.put(2) },
        "value" to flow { with2 { try { emit(1) } catch (e: Exception) { println("caught") } }; emit(2) },
    )
    for ((name, f) in flows) {
        println("-- $name")
        try { println(f.map { println("map $it"); it }.first()) } catch (e: Exception) { println("threw ${e is IllegalStateException}") }
        try { f.collect { println("got $it"); if (it == 1) throw Boom() } } catch (e: Exception) { println("threw ${e is IllegalStateException}") }
    }
}
