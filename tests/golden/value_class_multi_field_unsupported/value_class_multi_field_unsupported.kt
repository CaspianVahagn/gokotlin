// P-347 (ADR-0055): the value classes that Kotlin's full value classes allow and that have no Go struct form are reported at the declaration: an abstract
// or sealed value class and a value class that extends one (a Go struct value has no subtypes), a generic value class, a secondary constructor
abstract value class Shape {
    abstract fun area(): Int
}

value class Rect(val w: Int, val h: Int) : Shape() {
    override fun area(): Int = w * h
}

sealed value class Token

value class Word(val text: String, val at: Int) : Token()

value class Box<T>(val first: T, val second: T)

value class Span(val from: Int, val to: Int) {
    constructor(text: String) : this(0, text.length)
}

fun main() {
    println(Rect(2, 3).area())
    println(Word("a", 1).text)
    println(Box(1, 2).first)
    println(Span("abc").to)
}
