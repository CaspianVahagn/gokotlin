// P-477: what a list no longer holds is collected: clear() and the other operations that shorten a list zero the slots they give up.
import go.runtime.MemStats
import go.runtime.readMemStats
import go.runtime.gc

class Big(val data: ByteArray)

class Holder {
    val items = mutableListOf<Big>()
}

private val kept = mutableListOf<MutableList<Big>>()

private fun big() = Big(ByteArray(16 * 1024 * 1024))

private fun heapMiB(): Int {
    gc()
    val stats = MemStats()
    readMemStats(stats)
    return (stats.heapAlloc / (1024u * 1024u)).toInt()
}

private fun report(name: String) {
    println("$name ${if (heapMiB() < 12) "collected" else "kept"}")
}

private fun filled(): MutableList<Big> {
    val xs = mutableListOf<Big>()
    xs.add(big())
    xs.add(big())
    kept.add(xs)
    return xs
}

private fun emptyIt(xs: MutableList<Big>) {
    xs.clear()
}

fun main() {
    val local = filled()
    local.clear()
    report("clear")

    emptyIt(filled())
    report("clear of a parameter")

    val h = Holder()
    h.items.add(big())
    h.items.clear()
    report("clear of a property")

    val removed = filled()
    removed.removeAt(1)
    removed.removeAt(0)
    report("removeAt")

    val byPredicate = filled()
    byPredicate.removeAll { it.data.size > 0 }
    report("removeAll")

    val retained = filled()
    retained.retainAll { it.data.size == 0 }
    report("retainAll")

    val minus = filled()
    minus.removeAll(minus.toTypedArray())
    report("removeAll of an array")

    println(kept.size + h.items.size)
}
