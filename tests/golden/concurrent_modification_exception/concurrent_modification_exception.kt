// P-872: ConcurrentModificationException can be thrown, extended and caught; gokt itself throws it nowhere
class Own(m: String) : ConcurrentModificationException(m)
fun t(f: () -> Unit) { try { f() } catch (e: ConcurrentModificationException) { println("cme ${e.message} ${e.cause?.message} ${e is RuntimeException}") } catch (e: RuntimeException) { println("other ${e.message}") } }
fun main() {
    t { throw ConcurrentModificationException() }
    t { throw ConcurrentModificationException("a") }
    t { throw ConcurrentModificationException("a", IllegalStateException("c")) }
    t { throw ConcurrentModificationException(IllegalStateException("c")).also { println(it.cause?.message) }.let { ConcurrentModificationException("x") } }
    t { throw Own("own") }
    t { throw IllegalStateException("ise") }
    val e: Any = ConcurrentModificationException("q"); println(e is ConcurrentModificationException); println(e as? NoSuchElementException == null)
    val m = mutableMapOf(1 to 1, 2 to 2)
    try { for (k in m.keys.toList()) m.remove(k) } catch (e: ConcurrentModificationException) { println("no") }
    println(m.size)
}
