import kotlin.math.sign
import kotlin.math.round
import kotlin.math.max
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.math.ln

fun main() {
    // the values come from a variable: a constant 0.0 / 0.0 would not compile in Go
    val zero = 0.0
    val nan = zero / zero
    val inf = 1.0 / zero
    val negZero = -zero
    println(nan.isNaN())
    println(inf.isInfinite())
    println((-inf).isInfinite())
    println(1.0.isNaN())
    println(nan)
    println(inf)
    println(-inf)
    println(negZero)
    println(sign(negZero))
    println(round(0.5))
    println(round(1.5))
    println(round(-0.5))
    println(round(2.4999))
    println(max(nan, 1.0))
    println(abs(negZero))
    println(sqrt(-1.0))
    println(ln(0.0))
    println(zero == negZero)
}
