class Circle(val r: Double)
class Dog

fun main() {
    val a: Any = Dog()
    println("before")
    val c = a as Circle
    println("unreachable " + c.r)
}
