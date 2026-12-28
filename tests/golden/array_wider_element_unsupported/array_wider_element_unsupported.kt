// P-784: an array that exists is no array of the wider element type in Go, and a copy would not see a later write to it: a diagnostic with a way out (golden array_wider_element_way_out)
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
class Ci(val r: Int) : Shape { override fun area(): Int = 3 * r * r }
class Box<out T>(val v: T)
class Scene(val shapes: Array<out Shape>)
fun total(xs: Array<out Shape>): Int = xs.sumOf { it.area() }
fun maybe(xs: Array<out Shape>?): Int? = xs?.size
fun show(xs: Array<out Any?>): Int = xs.size
fun boxes(xs: Array<out Box<Shape>>): Int = xs.size
fun fill(xs: Array<in Sq>) { xs[0] = Sq(9) }
fun result(xs: Array<Sq>): Array<out Shape> = xs
fun call(f: () -> Array<out Shape>): Int = total(f())
fun make(): Array<Sq> = arrayOf(Sq(4))
fun <T : Shape> generic(xs: Array<T>): Int = total(xs)
class Holder(xs: Array<Sq>) { val a: Array<out Shape> = xs }

fun main() {
    val cs = arrayOf(Sq(3))
    println(total(cs)); println(total(make())); println(Scene(cs).shapes.size)
    val opt: Array<Sq>? = cs
    println(maybe(opt)); println(show(arrayOf(1, 2).copyOf()))
    println(boxes(arrayOf(Box(Sq(1))).copyOf()))
    fill(arrayOf<Shape>(Ci(1)))
    println(call(::make)); println(call { cs })
    val list: List<Array<out Shape>> = listOf(cs)
    val m = mapOf("a" to cs); val wide: Map<String, Array<out Shape>> = m
    val p = Pair(cs, 1); val widePair: Pair<Array<out Shape>, Int> = p
    val nested = arrayOf(cs); println(rows(nested))
    val mixed: Array<out Shape> = if (cs.size > 1) cs else arrayOf(Ci(1))
    var later: Array<out Shape> = arrayOf(Ci(1)); println(later.size); later = cs
    println(list.size + wide.size + widePair.second + mixed.size + later.size)
    val alias: Array<out Shape> = cs; println(alias.size); println(total(alias))
}
fun rows(xs: Array<out Array<out Shape>>): Int = xs.size
