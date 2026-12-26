// P-644 (GG-003): a function of the stdlib that is one Go function is that function as a value: `::sqrt` is `math.Sqrt`.
import kotlin.math.*
fun twice(f: (Double) -> Double, x: Double) = f(f(x))
fun two(f: (Double, Double) -> Double) = f(3.0, 4.0)
val root: (Double) -> Double = ::sqrt
class Shape(val f: (Double) -> Double = ::sin)
fun main() {
    println(listOf(1.0, 4.0).map(::sqrt))
    println(twice(::sqrt, 16.0))
    println(two(::hypot) + two(::atan2) + two(Double::pow))
    println(root(9.0))
    println("aB1c".filter(Char::isLetter))
    println("aB1c".count(Char::isDigit))
    println("aB1c".map(Char::uppercaseChar))
    println(Shape().f(0.0) + Shape(::cos).f(0.0))
    val fs: List<(Double) -> Double> = listOf(::floor, ::ceil, ::abs)
    println(fs.contains(::floor))
    println(fs.map { it(-1.5) })
}
