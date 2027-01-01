// P-878: `val x: String? by lazyOf(null)`: the Lazy of a null has the type of the property
class H { val c: String? by lazyOf(null); val d: Int? by lazyOf(null); val e: Any? by lazyOf(null); val l: List<Int>? by lazyOf(null) }
val t: String? by lazyOf(null)
fun main() { println(H().c); println(H().c == null); println(H().d); println(H().e); println(H().l); println(t ?: "x"); try { gen() } catch (e: IllegalStateException) { println(e.message) } }
val none = lazyOf(null)
class G { val c: String? by none; val x: Int by lazyOf(error("no")) }
fun gen() { val g = G(); println(g.c) }
