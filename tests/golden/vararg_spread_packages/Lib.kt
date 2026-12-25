// P-507: `f(*arr)` into a library package: the header records which functions write to their `vararg` array or keep it (`writes=xs`); an open or interface member of a library gets a copy.
package lib

interface Sink { fun put(vararg xs: Int): Int }
open class First : Sink { override fun put(vararg xs: Int): Int { xs[0] = 90; return xs[0] } }
class Reads { fun total(vararg xs: Int): Int { var t = 0; for (x in xs) t += x; return t } }
class Kept(vararg val xs: Int)
class Row(vararg xs: String, val sep: String) { val text = xs.joinToString(sep) }
private class Hidden : Sink { override fun put(vararg xs: Int): Int { xs[1] = 80; return xs[1] } }
fun hidden(): Sink = Hidden()
fun wipe(vararg xs: Int): Int { xs[0] = 0; return xs.size }
fun size(vararg xs: Int): Int = xs.size
fun onto(s: Sink, xs: IntArray): Int = s.put(*xs)
class Through(private val s: Sink) : Sink by s
fun drain(s: Iterable<Int>, vararg xs: Int): Int { var t = 0; for (i in s) t += i; return t + xs[0] }
