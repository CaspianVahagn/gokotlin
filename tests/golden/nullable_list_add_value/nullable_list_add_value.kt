// P-96, S3-09: a non-null value of a value type put into a list whose element type is nullable is boxed, as a local is.
fun half(x: Double): Double = x / 2
fun seven(): Int = 7

fun main() {
    val xs = mutableListOf<Double?>()
    xs.add(half(3.0))
    val ys = mutableListOf<Int?>()
    ys.add(1 + 2)
    println(xs)
    println(ys)
    xs.add(null)
    xs[0] = half(1.0)
    xs.set(1, half(4.0))
    println(xs)
    ys.add(seven())
    ys[0] = seven() - 1
    println(ys)
    ys.addAll(listOf<Int?>(4, 5))
    println(ys)
    println(listOf<Int?>(seven()))
}
