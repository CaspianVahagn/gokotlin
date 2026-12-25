// P-06, P-505: what a sequence cannot do is an error at the call: an iterator that is read by hand (nobody would stop it), other suspend functions in the block, a `yield` in a lambda that is not inlined.
import kotlinx.coroutines.delay

suspend fun plain() {}

fun main() {
    val it = iterator {
        yield("a")
    }
    println(it.hasNext())
    println(sequenceOf(1).asIterable().first())
    println(sequence { yield(1); delay(1) }.toList())
    println(sequence { yield(1); plain() }.toList())
    println(sequence { listOf(1).asSequence().map { yield(it) } }.toList())
}
