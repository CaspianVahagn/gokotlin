package shapes

// P-198d: a library compiled alone with an empty demand. Each declaration below could have a helper that only a program asks for
// (a key struct, an erased interface, a Go function of an inline function, a default-argument helper); none is made.

data class Point(val x: Int, val y: Int)

class Box<T>(val value: T) {
    fun describe(): String = "Box($value)"
}

inline fun twice(x: Int): Int = x * 2

private val defaultGreeting = "hello"

fun greet(name: String, greeting: String = defaultGreeting): String = "$greeting, $name"

// one package, yet exported: the program is another Go package (P-41)
internal fun hidden(): Int = 42

open class Shape(val name: String) {
    open fun area(): Double = 0.0
}
