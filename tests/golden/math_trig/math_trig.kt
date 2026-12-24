// P-477 (EV-023): the inverse and hyperbolic functions of kotlin.math are Go's math.
import kotlin.math.*

private fun show(x: Double) {
    println(round(x * 1000000.0) / 1000000.0)
}

fun main() {
    show(asin(1.0))
    show(acos(0.0))
    show(atan(1.0))
    show(sinh(1.0))
    show(cosh(1.0))
    show(tanh(1.0))
    show(asinh(1.0))
    show(acosh(2.0))
    show(atanh(0.5))
    println(acos(2.0).isNaN())
    println(atanh(1.0))
    println(asin(1.0f))
    println(acos(1.0f))
    println(atan(0.0f))
    println(sinh(0.0f))
    println(cosh(0.0f))
    println(tanh(0.0f))
    println(asinh(0.0f))
    println(acosh(1.0f))
    println(atanh(0.0f))
}
