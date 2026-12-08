fun size(xs: Map<String, Double?>) = xs.size

fun main() {
    val ds: Map<String, Double> = mapOf("a" to 1.5)
    println(size(ds))
}
