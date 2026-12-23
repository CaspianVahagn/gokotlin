// P-448 (MQ-013): the call of an inline `Unit` function as an expression body, a branch or a returned value; its last statement has the value `Unit?` (`x?.let(block)`), which
// is dropped.
import go.sync.Mutex
import gokotlin.concurrent.withLock

class Box(val n: Int)

class Boxes {
    private val lock = Mutex()
    private val boxes = mutableMapOf("a" to Box(1))

    private inline fun withBox(id: String, block: (Box) -> Unit) {
        lock.withLock { boxes[id]?.let(block) }
    }

    private inline fun lastLet(id: String, block: (Box) -> Unit) {
        boxes[id]?.let { block(it) }
    }

    private inline fun lastWhen(id: String, block: (Box) -> Unit) {
        when (id) {
            "a" -> boxes[id]?.let(block)
            else -> println("other $id")
        }
    }

    fun show(id: String) = withBox(id) { println("box ${it.n}") }
    fun last(id: String): Unit = lastLet(id) { println("last ${it.n}") }
    fun viaWhen(id: String) = lastWhen(id) { println("when ${it.n}") }
    fun returned(id: String) {
        return withBox(id) { println("returned ${it.n}") }
    }
    fun branch(id: String) = if (id == "a") withBox(id) { println("branch ${it.n}") } else println("else")
}

fun main() {
    val b = Boxes()
    for (id in listOf("a", "z")) {
        b.show(id)
        b.last(id)
        b.viaWhen(id)
        b.returned(id)
        b.branch(id)
    }
}
