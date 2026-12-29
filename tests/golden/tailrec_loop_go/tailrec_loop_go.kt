import go.encoding.json.unmarshal
import gokotlin.concurrent.*
import kotlinx.coroutines.*

// P-807: a parameter whose address Go gets, that a goroutine or a `defer` keeps, in suspend, `@Throws` functions and `main(args)`

// the value that Go wrote goes on to the next round
tailrec fun written(n: Int, k: Int): String {
    if (k == 3) unmarshal("77".toByteArray(), ptr(n))
    return if (k == 0) "$n" else written(n, k - 1)
}
// as with the calls, the defers of all rounds run at the end, the last round's first
tailrec fun defers(n: Int): Int { defer { print("d$n ") }; return if (n == 0) 0 else defers(n - 1) }
tailrec fun goroutines(n: Int, ch: Chan<Int>): Int { go { ch.send(n) }; return if (n == 0) 0 else goroutines(n - 1, ch) }
tailrec suspend fun suspending(n: Int, acc: Int): Int { yield(); return if (n == 0) acc else suspending(n - 1, acc + n) }
tailrec suspend fun starts(n: Int, s: CoroutineScope, out: MutableList<Deferred<Int>>) { out += s.async { n * 2 }; if (n > 0) starts(n - 1, s, out) }
@Throws(IllegalStateException::class) tailrec fun checked(n: Int): Int { if (n < 0) throw IllegalStateException("neg"); return if (n == 0) 1 else checked(n - 1) }

var runs = 0
tailrec fun main(args: Array<String>) {
    if (++runs < 3) return main(arrayOf("again"))
    println("$runs ${written(5, 4)}")
    defers(2); println()
    val c = Chan<Int>(4); goroutines(3, c); println(List(4) { c.receive() }.sorted())
    runBlocking {
        println(suspending(100, 0))
        val out = ArrayList<Deferred<Int>>(); starts(3, this, out); println(out.map { it.await() })
    }
    println(checked(5))
}
