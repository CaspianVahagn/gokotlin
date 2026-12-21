// String.toDouble / toDoubleOrNull beyond the Double range (P-439): Infinity or 0.0, not an error
fun main() {
    println("1e400".toDouble())
    println("-1e400".toDouble())
    println("1e-400".toDouble())
    println("2.5".toDouble())
    println("1e400".toDoubleOrNull())
    println("-1e400".toDoubleOrNull())
    println("x".toDoubleOrNull())
    try {
        println("x".toDouble())
    } catch (e: NumberFormatException) {
        println(e.message)
    }
}
