sealed class Lookup {
    class Found(val value: Int) : Lookup()
    data class Failed(val reason: String) : Lookup()
    class Missing : Lookup()
}

sealed interface Shape {
    class Circle(val r: Int) : Shape
    object Unit : Shape
}

fun describe(l: Lookup): String = when (l) {
    is Lookup.Found -> "found ${l.value}"
    is Lookup.Failed -> "failed ${l.reason}"
    is Lookup.Missing -> "missing"
}

fun area(s: Shape): Int = when (s) {
    is Shape.Circle -> s.r * 3
    Shape.Unit -> 1
}

fun main() {
    println(describe(Lookup.Found(1)))
    println(describe(Lookup.Failed("boom")))
    println(describe(Lookup.Missing()))
    println(Lookup.Failed("x"))
    println(area(Shape.Circle(2)))
    println(area(Shape.Unit))
}
