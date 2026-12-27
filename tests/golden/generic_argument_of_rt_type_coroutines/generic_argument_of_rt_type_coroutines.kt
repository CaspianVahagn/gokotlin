// P-765: the same for a Job, a Flow, a channel of one direction and a suspend function
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.channels.*
class Key<V>(val value: V)
fun <T> wrap(x: T): Key<T> = Key(x)

suspend fun <T> later(x: T): Key<T> { delay(1); return Key(x) }
suspend fun <T> two(a: T, b: T): List<T> = listOf(a, b)
fun main() = runBlocking {
    val c = compareBy<Int> { it }
    val a: List<Key<Comparator<Int>>> = listOf(later(c), Key(reverseOrder()))
    println(a.size)
    println(two(c, reverseOrder()).map { it.compare(1, 2) })
    val f = flow { emit(1); emit(2) }
    val fs: List<Key<Flow<Int>>> = listOf(Key(f), Key(f.map { it + 1 }), Key(listOf(4).asFlow()))
    println(fs.map { it.value.toList() })
    val d: Deferred<Key<Comparator<Int>>> = async { Key(c) }
    println(d.await().value.compare(2, 1))
    val job: Job = async { 3 }
    println(listOf<Key<Job>>(Key(job), wrap(job), Key<Job>(launch { })).onEach { it.value.join() }.size)
    val ch = Channel<Int>(1)
    val rc: ReceiveChannel<Int> = ch
    val sc: SendChannel<Int> = ch
    sc.send(5)
    val rs: List<Key<ReceiveChannel<Int>>> = listOf(Key(rc), wrap(rc), Key<ReceiveChannel<Int>>(ch))
    println(rs.first().value.receive())
    println(listOf<Key<SendChannel<Int>>>(Key(sc), Key<SendChannel<Int>>(ch)).size)
    val x = withContext(Dispatchers.Default) { c }
    println(listOf<Key<Comparator<Int>>>(Key(x), Key(c)).size)
    val e: Exception = CancellationException("no")
    println(listOf<Key<Exception>>(Key(e), wrap(e)).map { it.value.message })
}
