interface Shape
class Circle : Shape

fun main() {
    val circles: Pair<Int, List<Circle>> = Pair(1, listOf(Circle()))
    // Go's generic Pair is invariant and a slice of other elements is no type assertion away: a diagnostic, not a panic at run time (P-119, Q471)
    val shapes: Pair<Int, List<Shape>> = circles
    println(shapes.first)
}
