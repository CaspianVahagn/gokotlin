// P-347: with Kotlin's full value classes a value class with several properties compiles (golden `value_class_multi_field`, where the former case of this
// golden went); a value class of one property that extends an abstract value class is reported like one of several (golden `value_class_multi_field_unsupported`)
abstract value class Measure

value class Meters(val v: Int) : Measure()

fun main() {
    println(Meters(1).v)
}
