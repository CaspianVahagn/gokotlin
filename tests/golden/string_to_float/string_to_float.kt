// String.toFloat / toFloatOrNull (P-437, EV-019): as toDouble, in float32
fun main() {
    println("1.5".toFloat())
    println("-0.25".toFloat())
    println("0.1".toFloat())
    println("1e40".toFloat())
    println("-1e40".toFloat())
    println("2.5".toFloatOrNull())
    println("x".toFloatOrNull())
    try {
        println("x".toFloat())
    } catch (e: NumberFormatException) {
        println(e.message)
    }
}
