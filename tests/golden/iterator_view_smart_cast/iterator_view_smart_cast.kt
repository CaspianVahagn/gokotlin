// P-723: the smart cast of a `var` of a wider Iterator type reads the class behind the view rt.WidenIterator
interface Named : Iterator<Int> { val name: String }
class It(val n: Int) : Named { var i = 0; override val name get() = "It$n"; override fun next() = i++; override fun hasNext() = i < n }
class Box<T>(val v: T) : Iterator<T> { var done = false; override fun next(): T { done = true; return v }; override fun hasNext() = !done }
fun take(i: It) = i.n
fun named(n: Named) = n.name
fun main() {
    var v: Iterator<Number> = It(1); v = It(2)
    println(v.next()); println(v.next()); println(v.hasNext()); println(take(v)); println(named(v)); println(v.name)
    var w: Iterator<Number>? = null; w = It(5); println(w.next()); println(w.n)
    var b: Iterator<Any> = Box(1); b = Box(2); println(b.v + 1); println(b.next() + 1); println(b.hasNext())
    var i: Iterator<Number> = It(1); i = It(7); val k: Named = i; println(k.name); val x: Number = i.next(); println(x)
    var e: Iterator<Int> = It(1); e = It(8); println(e.n); println(e.next())
    var n: Named = It(1); n = It(9); println(n.n)
    val c = It(3)
    var s: Iterator<Number> = It(1); s = c; println(s === c); println(s !== c)
}
