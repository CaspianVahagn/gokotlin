// P-327: the value class shapes that have no Go form are reported at the declaration, never emitted as Go that does not compile. A value class over an
// interface, a class or a nullable type is supported (golden `value_class_over_interface`); a multi-field value class is reported before fir2ir (golden
// `value_class_unsupported`).
value class Box<T>(val value: T)

value class Celsius(val degrees: Double) {
    constructor(text: String) : this(text.toDouble())
}

fun main() {
    println(Box(1).value)
    println(Celsius("21.5").degrees)
}
