// P-487: `return` of an overridden `T?` in `try`, `catch` and `finally`, delegating to another source.
class Bad(m: String) : Exception(m)
interface Source<T> { fun next(n: Int): T? }
class I : Source<Int> { override fun next(n: Int): Int? = if (n > 2) throw Bad("b$n") else if (n == 1) null else n }
class J(val s: Source<Int>) : Source<Int> { override fun next(n: Int): Int? = try { s.next(n) } catch (e: Bad) { -1 } }
class Kk : Source<List<Int>> { override fun next(n: Int): List<Int>? { val r = try { if (n == 0) throw Bad("z"); listOf(n) } catch (e: Bad) { null }; return r } }
class M : Source<Int> { override fun next(n: Int): Int? { try { if (n == 0) return null; if (n == 1) throw Bad("one"); return n } catch (e: Bad) { return e.message?.length } finally { println("fin$n") } } }
fun main() { val i = I(); println(i.next(0)); println(i.next(1)); val s: Source<Int> = i; println(s.next(2)); try { s.next(3) } catch (e: Bad) { println(e.message) }; try { i.next(4)?.plus(1) } catch (e: Bad) { println(e.message) }; println(J(i).next(5)); println(J(i).next(1)); println(Kk().next(0)); println(Kk().next(3)); for (k in 0..2) println(M().next(k)) }
