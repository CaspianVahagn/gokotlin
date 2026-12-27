// P-775: the Go value of these type arguments is not one of the bound, whose operations the body uses
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }

fun <T, C : Collection<T>> C.second(): Int = this.size
fun <T : List<Shape>> biggest(x: T): T { println(x.maxOf { it.area() }); return x }
fun <T : List<Shape>> handsOn(x: T): T = biggest(x)
fun <T : List<Shape>, R> into(x: T, f: (T) -> R): R { println(x.size); return f(x) }
class Box<C : Collection<Int>>(val items: C) { fun total() = items.sum() }
open class Base<C : Collection<Int>>(val items: C) { fun total() = items.sum() }
class Sub(xs: Set<Int>) : Base<Set<Int>>(xs)
interface Source<C : Collection<Int>> {
    fun items(): C
    fun total() = items().sum()
}
class Sets : Source<Set<Int>> { override fun items() = setOf(1) }
fun <T : MutableCollection<Int>> grow(x: T) = x.size
fun <T : List<*>> anyList(x: T) = x.size

// only keeps its T
fun <T : List<Shape>> keep(x: T): T = x

fun main() {
    println(setOf(1).second())
    val sq = listOf(Sq(1))
    println(biggest(sq))
    println(handsOn(sq))
    println(into(sq) { it.first().s })
    println(Box(setOf(1)).total())
    println(grow(mutableListOf(1)))
    println(anyList(sq))
    println(keep(sq).size)
}
