package app

import lib.Counter
import lib.Holder
import lib.IntSource
import lib.Names
import lib.Source
import lib.drain
import lib.sum

class Mine : IntSource { override fun put(x: Int?): String = if (x == null) "none" else "m${x + 1}" }
class Sub(k: Int) : Counter(k) { override fun next(): Int? = super.next()?.takeIf { it > 0 }; override val last: Int? get() = super.last?.plus(100) }
class Risky : Source<Long> { @Throws(IllegalStateException::class) fun risky(): Long? = next(); override fun next(): Long? = throw IllegalStateException("r") }

fun main() {
    val m = Mine(); println(m.next()); println(m.put(1)); println(m.put(null)); println(m.last); println(sum(m))
    val s = Sub(3); println(s.next()?.plus(1)); drain(s) { println(it) }; println(s.last); println(s.put(null)); val c: Counter = Sub(9); println(c.next()); println(c.last); println(sum(c)); println(Counter(2).next()); println(Counter(null).last)
    println(Names("a").next()); println(Names(null).last); println(Names("b").last?.length); println(Names("b").put("z")); println(Holder(2).next()?.first()); println(Holder("x").put(null));
}
