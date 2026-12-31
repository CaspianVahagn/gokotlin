// P-868: only a type of Go is a GoErrorValue; an exception class is the error of Kotlin
class Mine : GoErrorValue

object Only : GoErrorValue

fun check(x: Any): Boolean = x is GoErrorValue

fun main() {
    println(check(Mine()))
}
