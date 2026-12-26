// P-650: a type parameter that can only be a Double is an `any` in Go, whose comparison is `equals`; Kotlin compares it as IEEE.
fun <T : Double> eq(a: T, b: T) = a == b
fun <T : Float?> ne(a: T, b: T) = a != b

fun main() {
    println(eq(Double.NaN, Double.NaN))
    println(ne(Float.NaN, Float.NaN))
}
