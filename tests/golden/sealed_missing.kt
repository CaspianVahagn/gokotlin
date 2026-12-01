sealed interface Shape
class Sq(val s: Int) : Shape
class Ci(val r: Int) : Shape

fun area(s: Shape): Int = when (s) {
    is Sq -> s.s * s.s
}

fun main() {
    println(area(Sq(2)))
}
