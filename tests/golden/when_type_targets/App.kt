// P-742: `is` branches of a `when` whose Go case is Kotlin's test
import colors.Signal
import kotlin.random.Random

interface Shape
enum class Color : Shape { RED, GREEN }
enum class Op {
    ADD { override fun apply(a: Int, b: Int) = a + b },
    SUB { override fun apply(a: Int, b: Int) = a - b };
    abstract fun apply(a: Int, b: Int): Int
}
class Square : Shape
interface Source<T> { fun next(): T }
class Ones : Source<Int> { override fun next() = 1 }
class Res : AutoCloseable { override fun close() {} }
@JvmInline value class Name(val s: String)

fun kind(x: Any) = when (x) {
    is Color -> "color ${x.name}"
    is Signal -> "signal ${x.ordinal}"
    is Op -> "op ${x.apply(3, 1)}"
    else -> "?"
}
fun optional(x: Any?) = when (x) { is Color? -> "color or null"; else -> "no" }
fun shape(x: Shape?) = when (x) { is Color -> x.ordinal; is Square -> 7; else -> -1 }
// the static type decides
fun source(x: Ones?) = when (x) { is Source<*> -> "source ${x.next()}"; else -> "?" }
fun comparable(x: Comparable<*>?) = when (x) { is Comparable<*> -> "c $x"; else -> "?" }
fun text(x: String) = when (x) { is Comparable<*> -> "c $x"; else -> "?" }
fun color(x: Color) = when (x) { is Comparable<*> -> "c $x"; else -> "?" }
fun name(x: Name) = when (x) { is Name -> x.s; else -> "?" }
fun number(x: Int) = when (x) { is Number -> "n $x"; else -> "?" }
fun <T : Comparable<T>> bounded(x: T) = when (x) { is Comparable<*> -> "c $x"; else -> "?" }
fun closed(x: Res?) = when (x) { is AutoCloseable -> "closeable"; else -> "?" }
fun stdlib(x: Any) = when (x) {
    is StringBuilder -> "builder"
    is Random -> "random"
    is Char -> "char"
    is UInt -> "uint"
    else -> "?"
}

fun main() {
    for (x in listOf<Any>(1, Color.GREEN, Signal.GO, Op.ADD, Op.SUB, Square())) println(kind(x) + ", " + optional(x))
    println(optional(null) + ", " + optional(Color.RED))
    println(listOf(shape(Color.GREEN), shape(Square()), shape(null)))
    println(source(Ones()) + " " + source(null))
    println(comparable(1) + " " + comparable(null))
    println(text("t") + " " + color(Color.RED) + " " + name(Name("n")) + " " + number(2) + " " + bounded(3))
    println(closed(Res()) + " " + closed(null))
    println(listOf<Any>(StringBuilder(), Random(1), 'a', 2u, 5).map { stdlib(it) })
}
