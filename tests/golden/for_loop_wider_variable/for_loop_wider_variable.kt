// P-784: the variable of a loop that is declared wider than the elements (`for (x: Shape? in squares)`, `squares.map<Shape?, R> { }`): a null element is null where it is used as a `Shape?`, and `--prod` compiles
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
fun area(x: Shape?): Int = if (x == null) -1 else x.area()

fun main() {
    val squares = listOf(Sq(2), null)
    for (x: Shape? in squares) println(area(x))
    println(squares.map<Shape?, Int> { area(it) })
    val array = arrayOf(null, Sq(3))
    for (x: Shape? in array) println(area(x))
    for (x: Any in listOf(Sq(1))) println(x is Shape)
    val lambdas = ArrayList<() -> Shape?>()
    for (x: Shape? in squares) lambdas.add { x }
    println(lambdas.map { area(it()) })
    val kept = mutableListOf<Shape?>()
    for (x: Shape? in squares) kept += x
    println(kept.count { it == null })
}
