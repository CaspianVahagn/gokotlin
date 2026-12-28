// P-784: an array that is made where another element type is expected is made with that one: `arrayOf(Sq(3))` for an `Array<out Shape>` is a `[]Shape`
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
class Ci(val r: Int) : Shape { override fun area(): Int = 3 * r * r }
class Box<out T>(val v: T)
class Scene(val shapes: Array<out Shape>, var extra: Array<out Shape?>? = null) { val first: Array<out Shape> = arrayOf(Sq(1)) }
data class Data(val a: Array<out Any?>)

fun total(xs: Array<out Shape>): Int = xs.sumOf { it.area() }
fun nulls(xs: Array<out Shape?>): Int { var n = 0; for (x in xs) if (x == null) n++; return n }
fun show(xs: Array<out Any?>): String = xs.joinToString("/") { if (it == null) "nil" else "$it" }
fun boxes(xs: Array<out Box<Shape>>): Int = xs.sumOf { it.v.area() }
fun rows(xs: Array<out Array<out Shape>>): Int = xs.sumOf { total(it) }
fun <T> count(xs: Array<out T>, x: T): Int = xs.count { it == x }
fun make(n: Int): Array<out Shape> = if (n > 1) arrayOf(Sq(n)) else arrayOf(Ci(n), Ci(2))
fun parts(vararg xs: Any?): Int = xs.size
fun byDefault(xs: Array<out Shape> = arrayOf(Sq(5))): Int = total(xs)
fun apply(f: () -> Array<out Shape>): Int = total(f())

fun main() {
    println(total(arrayOf(Sq(3))))
    println(total(arrayOf(Sq(1), Ci(1))))
    println(total(Array(3) { Sq(it) }))
    println(total(emptyArray()))
    println(nulls(arrayOf(Sq(1), null)))
    println(nulls(arrayOf<Sq?>(null, null)))
    println(show(arrayOf(1, 2)))
    println(show(arrayOf(1, null)))
    println(show(arrayOf("a", null)))
    println(show(arrayOf(1.5, 2.0)))
    println(boxes(arrayOf(Box(Sq(2)), Box(Sq(3)))))
    println(rows(arrayOf(arrayOf(Sq(2)), arrayOf(Sq(3), Sq(1)))))
    println(count(arrayOf(1, 2, 1), 1))
    println(total(make(1)) + total(make(4)))
    println(parts(*arrayOf(1, 2), "x"))
    println(byDefault())
    println(apply { arrayOf(Sq(6)) })
    val scene = Scene(arrayOf(Sq(2)), arrayOf(Sq(1), null))
    println(total(scene.shapes) + total(scene.first))
    scene.extra = arrayOf(Sq(1), Sq(2), null, null)
    println(scene.extra?.count { it == null })
    println(show(Data(arrayOf(7, 8)).a))
    val byName = mapOf<String, Array<out Shape>>("a" to arrayOf(Sq(1)), "b" to arrayOf(Ci(1)))
    println(byName.values.sumOf { total(it) })
    val pair: Pair<Array<out Shape>, Int> = Pair(arrayOf(Sq(3)), 1)
    println(total(pair.first))
    // a smart cast after an assignment
    var y: Array<out Shape> = arrayOf(Ci(1))
    println(total(y))
    y = arrayOf(Sq(3), Sq(4))
    println(y[1].s)
    for (q in y) println(q.s)
    println(total(y))
}
