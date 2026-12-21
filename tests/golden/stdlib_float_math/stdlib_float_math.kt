// the Float overloads of kotlin.math (P-437, EV-015): each is the Double function on float32
import kotlin.math.*

fun main() {
    val a = -2.5F
    println(abs(a))
    println(sqrt(16.0F))
    println(floor(2.7F))
    println(ceil(2.1F))
    println(round(2.5F))
    println(round(3.5F))
    println(round(-2.5F))
    println(sign(-2.0F))
    println(sign(0.0F))
    println(min(1.5F, -2.0F))
    println(max(1.5F, -2.0F))
    println(2.0F.pow(10))
    println(2.0F.pow(0.5F))
    println(sin(0.0F))
    println(cos(0.0F))
    println(tan(0.0F))
    println(exp(0.0F))
    println(ln(1.0F))
    println(log10(100.0F))
    println(hypot(3.0F, 4.0F))
    println(atan2(1.0F, 1.0F) * 4)
    println(abs(-0.0F))
    println(abs(-3))
}
