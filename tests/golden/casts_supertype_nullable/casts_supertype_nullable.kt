class Src : Iterator<Int> {
    var i = 0
    override fun hasNext() = i < 2
    override fun next() = ++i
}
class Desc : Comparator<Int> {
    override fun compare(a: Int, b: Int) = b - a
}
class It(val n: Int) : Iterable<Int> {
    override fun iterator(): Iterator<Int> = listOf(n).iterator()
}
open class Animal(val name: String)
class Dog(name: String) : Animal(name)
class Box<T>(var t: T)
var calls = 0
fun src(b: Boolean): Src? { calls++; return if (b) Src() else null }
fun desc(b: Boolean): Desc? { calls++; return if (b) Desc() else null }
fun ml(b: Boolean): MutableList<Int>? = if (b) mutableListOf(1) else null
fun dogs(b: Boolean): List<Dog>? = if (b) listOf(Dog("d")) else null
fun it(b: Boolean): It? = if (b) It(1) else null
fun take(c: Comparator<Int>) = c.compare(1, 2)
fun main() {
    println((src(true) as Iterator<Int>).next())
    println(src(false) as Iterator<Int>?)
    println(src(false) as? Iterator<Int>)
    try { val x = src(false) as Iterator<Int>; println(x.next()) } catch (e: NullPointerException) { println("NPE1") }
    println(take(desc(true) as Comparator<Int>))
    println(desc(false) as? Comparator<Int>)
    println(desc(false) as Comparator<Int>?)
    try { val x = desc(false) as Comparator<Int>; println(take(x)) } catch (e: NullPointerException) { println("NPE2") }
    println(calls)
    println(ml(true) as List<Int>)
    println(ml(false) as List<Int>?)
    try { println(ml(false) as List<Int>) } catch (e: NullPointerException) { println("NPE3") }
    println((dogs(true) as List<Animal>).map { it.name })
    println(dogs(false) as List<Animal>?)
    try { println((dogs(false) as List<Animal>).size) } catch (e: NullPointerException) { println("NPE4") }
    println(it(false) as Iterable<Int>?)
    try { val x = it(false) as Iterable<Int>; println(x.count()) } catch (e: NullPointerException) { println("NPE5") }
    println((it(true) as? Iterable<Int>)?.count())
    var c = Desc() as Comparator<Int>
    println(take(c))
    c = compareBy { it }
    println(take(c))
    val b = Box(Desc() as Comparator<Int>)
    b.t = compareBy { it }
    println(take(b.t))
    val l = listOf(Desc() as Comparator<Int>, compareBy<Int> { it })
    println(l.map { take(it) })
    var xs = listOf(1) as Iterable<Int>
    xs = It(3)
    println(xs.toList())
    val bi = Box(listOf(1) as Iterable<Int>)
    bi.t = It(4)
    println(bi.t.toList())
    var itr = Src() as Iterator<Int>
    itr = listOf(9).iterator()
    println(itr.next())
    val w = listOf(1) as Collection<Any>
    println(w)
}
