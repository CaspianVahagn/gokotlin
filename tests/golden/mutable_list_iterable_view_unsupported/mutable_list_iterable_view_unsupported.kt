// P-215: a MutableList as an Iterable of elements that rt.WidenIterable cannot convert is reported, as the same list as a List is (single value and function type).
interface Shape {
    fun area(): Int
}

class Sq(val s: Int) : Shape {
    override fun area(): Int = s * s
}

fun boxes(xs: MutableList<Int?>): Iterable<Any?> = xs
fun maybeBoxes(xs: MutableList<Int?>?): Iterable<Any?>? = xs
fun pairs(xs: MutableList<Pair<Sq, Int>>): Iterable<Pair<Shape, Int>> = xs
fun lists(xs: MutableList<MutableList<Int>>): Iterable<List<Int>> = xs
fun boxResults(f: () -> MutableList<Int?>): () -> Iterable<Any?> = f
fun pairParams(f: (Iterable<Pair<Shape, Int>>) -> Int): (MutableList<Pair<Sq, Int>>) -> Int = f

fun main() {
    println(boxes(mutableListOf(1, null)))
}
