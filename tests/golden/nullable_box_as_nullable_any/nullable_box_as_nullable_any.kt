// P-788: a nullable value that is a box in Go (`String?`, `Int?`, an enum, a value class) given to a `T?` whose `T` is `Any` or an interface: `rt.OptNil(rt.AnyOrNil(k))`
interface Shape { fun area(): Int }
@JvmInline value class Side(val s: Int) : Shape { override fun area() = s * s }
enum class Tile : Shape { ONE, TWO; override fun area() = ordinal + 1 }

class Box<T>(val v: T?)
open class Cell<T>(var v: T?) {
    fun set(x: T?) { v = x }
    fun or(x: T?, d: T): T = x ?: d
}
class AnyCell(k: String?) : Cell<Any>(k)
class ShapeCell(s: Side?) : Cell<Shape>(s)
interface Source<T> { fun next(): T? }
class Text(val k: String?) : Source<Any> { override fun next(): Any? = k }

fun <T> pick(a: T?, b: T): T = a ?: b
fun <T> show(v: T?): String = if (v == null) "null" else "v=$v"
fun <T> withDefault(a: T, b: T? = null): String = "$a/${b == null}"
fun <T> many(vararg xs: T?): String = xs.joinToString { if (it == null) "-" else "$it" }
fun <T> call(f: () -> T?): String = show(f())
fun <T> T?.orElse(d: T): T = this ?: d
fun <T : Shape> area(t: T?): Int = t?.area() ?: -1

var calls = 0
fun counted(s: String?): String? { calls++; return s }

fun probe(k: String?, i: Int?, d: Double?, side: Side?, tile: Tile?) {
    println("${Box<Any>(k).v} ${Box<Any>(k).v == null} ${Box<Any>(i).v} ${Box<Any>(i).v == null} ${Box<Any>(side).v == null} ${Box<Any>(tile).v}")
    println("${AnyCell(k).v} ${AnyCell(k).v == null} ${ShapeCell(side).v?.area()} ${ShapeCell(side).v == null}")
    println("${pick<Any>(k, 1)} ${pick<Any?>(i, null) == null} ${show<Any?>(i)} ${show<Comparable<*>>(k)} ${show<Number>(i)} ${show<Number>(d)}")
    println("${area<Shape>(side)} ${area<Shape>(tile)} ${pick<Shape>(side, Tile.TWO).area()}")
    val cell = Cell<Any>(k)
    cell.set(i); println("${cell.v} ${cell.v == null} ${cell.v is Int}")
    cell.v = k; println("${cell.v} ${cell.v == null} ${cell.or(i, "d")}")
    println("${withDefault<Any>(1, k)} ${withDefault<Any>(1)} ${many<Any?>(k, i, 1)} ${call<Any?> { k }} ${k.orElse<Any>(1)} ${Text(k).next() == null}")
    println("${k?.let { pick<Any>(it, 3) }} ${show<Any>(k?.length)} ${show<Any>(if (i == null) k else i)}")
    calls = 0; println("${show<Any>(counted(k))} ${Box<Any>(counted(k)).v} $calls")
}

fun main() {
    probe("k", 4, 1.5, Side(2), Tile.ONE)
    probe(null, null, null, null, null)
}
