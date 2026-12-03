// `suspend fun main` runs its body as the root coroutine (rt.RunMain); uncaught exceptions are reported by main as before (P-27)
suspend fun fetch(id: Int): String {
    if (id < 0) throw IllegalArgumentException("bad id $id")
    return "item$id"
}

suspend fun total(ids: List<Int>): Int {
    var sum = 0
    for (id in ids) sum += fetch(id).length
    return sum
}

suspend fun main() {
    println(fetch(1))
    try {
        fetch(-1)
    } catch (e: IllegalArgumentException) {
        println("caught ${e.message}")
    }
    // an inline lambda inlined into a suspend function may call suspend functions
    val items = listOf(1, 2, 3).map { fetch(it) }
    println(items)
    println(total(listOf(10, 20)))
    if (items.size == 3) return
    println("not reached")
}
