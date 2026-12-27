import holders.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class Word(val s: String) : Part { override fun writeTo(out: StringBuilder) { out.append(s) } }
class Own : Named() { override val buffer = StringBuilder("own") }

fun main() = runBlocking {
    val page = Page(StringBuilder("text "), "title")
    for (w in each(listOf(Word("a"), Word("b"))) { it.append(", ") }) w(page.text)
    println(bufferOf(page).toString() + page.title)
    println(Own().buffer.append("!").toString())
    val g = Guarded(Mutex(), 1)
    lockOf(g).withLock { g.n++ }
    println(g.n)
    val b = Buffers(listOf(StringBuilder("x")), mapOf("y" to StringBuilder("z")))
    println(strings(b.all[0], 1).append(b.byName.getValue("y").toString()).toString() + Names(StringBuilder("n"), 2).sync)
}
