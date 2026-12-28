// P-784: what the diagnostics of golden array_wider_element_unsupported say to write
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
class Box<out T>(val v: T)
fun total(xs: Array<out Shape>): Int = xs.sumOf { it.area() }
fun maybe(xs: Array<out Shape>?): Int? = xs?.size
fun show(xs: Array<out Any?>): String = xs.joinToString { "$it" }
fun nulls(xs: Array<out Shape?>): Int = xs.count { it == null }
fun boxes(xs: Array<out Box<Shape>>): Int = xs.sumOf { it.v.area() }
fun rows(xs: Array<out Array<out Shape>>): Int = xs.sumOf { total(it) }
fun fill(xs: Array<Shape>) { xs[0] = Sq(9) }
fun call(f: () -> Array<out Shape>): Int = total(f())
fun make(): Array<Sq> = arrayOf(Sq(4))
fun <T : Shape> generic(xs: Array<T>): Int = total(xs.map<T, Shape> { it }.toTypedArray())

fun main() {
    val made: Array<Shape> = arrayOf(Sq(3))
    println(total(made))
    fill(made); println(total(made))
    val cs = arrayOf(Sq(3), Sq(1))
    println(total(cs.map<Sq, Shape> { it }.toTypedArray()))
    val opt: Array<Sq>? = cs
    println(maybe(opt?.map<Sq, Shape> { it }?.toTypedArray()))
    println(show(arrayOf(1, 2).copyOf().map<Int, Any?> { it }.toTypedArray()))
    val some = arrayOf(Sq(1), null)
    println(nulls(some.map<Sq?, Shape?> { it }.toTypedArray()))
    val bs = arrayOf(Box(Sq(2)))
    println(boxes(bs.map<Box<Sq>, Box<Shape>> { Box<Shape>(it.v) }.toTypedArray()))
    val nested = arrayOf(cs)
    println(rows(nested.map<Array<Sq>, Array<out Shape>> { it.map<Sq, Shape> { it }.toTypedArray() }.toTypedArray()))
    println(call { make().map<Sq, Shape> { it }.toTypedArray() })
    println(generic(cs))
    val m = mapOf("a" to cs)
    val wide: Map<String, Array<out Shape>> = m.mapValues<String, Array<Sq>, Array<out Shape>> { it.value.map<Sq, Shape> { it }.toTypedArray() }
    println(wide.values.sumOf { total(it) })
    val p = Pair(cs, 1)
    val widePair: Pair<Array<out Shape>, Int> = Pair(p.first.map<Sq, Shape> { it }.toTypedArray(), p.second)
    println(total(widePair.first))
    val list = listOf(cs)
    val wideList: List<Array<out Shape>> = list.map<Array<Sq>, Array<out Shape>> { it.map<Sq, Shape> { it }.toTypedArray() }
    println(wideList.sumOf { total(it) })
}
