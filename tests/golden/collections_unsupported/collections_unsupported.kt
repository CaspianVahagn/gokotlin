// P-25 (ADR-0043): lists, Doubles and classes are keys by hashCode / equals; what stays unsupported is a nullable key and a Set or Map as a key.
fun main() {
    val byNullable = mutableMapOf<Int?, Int>()
    val bySet = setOf(setOf(1))
    // a nullable collection is as supported as the collection (Q199, ADR-0019): its key type is still checked
    val nullableByNullable: Map<Int?, Int>? = null
    println(nullableByNullable)
}
