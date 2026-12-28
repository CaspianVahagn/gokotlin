// P-514: the names of `( )` are property names of the value class since Kotlin 2.5; its `component1()` is not called (showcase 3d-transform, Teapot.kt)
value class Outline(val out: Double, val height: Double) {
    operator fun component1() = out
    operator fun component2() = height
}

fun main() {
    listOf(Outline(1.5, 2.5)).forEach { (r, h) -> println(r * h) }
    val (out, height) = Outline(1.5, 2.5)
    println(out * height)
}
