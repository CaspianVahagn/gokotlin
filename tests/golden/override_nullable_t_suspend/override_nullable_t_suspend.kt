// P-487: a suspend override of a `T?`.
import kotlinx.coroutines.*
interface Src<T> { suspend fun next(): T?; suspend fun put(x: T?): Int }
class SI(var n: Int) : Src<Int> { override suspend fun next(): Int? { delay(1); return if (n-- > 0) n else null }; override suspend fun put(x: Int?): Int { delay(1); return x ?: -1 } }
fun main() = runBlocking {
    val s = SI(2); while (true) { val x = s.next() ?: break; println(x) }; val i: Src<Int> = SI(3); println(i.next()); println(i.put(null)); println(s.put(4))
    val d = async { i.next() }; println(d.await())
}
