// P-487 (Q1222): an override for one type argument of a member with a `T?` has the rt.Opt[int] of the member it implements; loops, `?:`, `?.`, `!!`, `==`, a template, `Any?`.
interface Source<T> { fun next(): T? }
class Ints(val n: Int) : Source<Int> { var i = 0; override fun next(): Int? { if (i >= n) return null; i++; return i } }
class Direct : Source<Int> { override fun next(): Int? = 7 }
class Null : Source<Int> { override fun next(): Int? = null }
fun drain(s: Source<Int>): Int { var sum = 0; while (true) { val x = s.next() ?: break; sum += x }; return sum }
fun main() {
    println(drain(Ints(4)))
    val i = Ints(3); while (true) { val x = i.next() ?: break; println(x) }
    println(i.next() == null); println(i.next()); println("t ${i.next()}")
    val d = Direct(); println(d.next()!! + 1); println(d.next()?.plus(1)); println(d.next() == 7); println(d.next() ?: 0)
    val x = d.next(); if (x != null) println(x + 1)
    val s: Source<Int> = d; println(s.next()); println(Null().next()); println(Null().next()?.plus(2) ?: "none")
    val a: Any? = d.next(); println(a); println(listOf(d.next(), Null().next()))
}
