// P-06: the builders with a suspend lambda are not provided (they need coroutines, P-02, Q214): an error at the call, not wrong Go.
fun main() {
    val s = sequence {
        yield(1)
        yield(2)
    }
    println(s.toList())
    val it = iterator {
        yield("a")
    }
    println(it.hasNext())
}
