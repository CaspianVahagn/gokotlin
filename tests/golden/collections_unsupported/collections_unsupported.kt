fun main() {
    val byDouble = mutableMapOf<Double, Int>()
    val bySet = setOf(listOf(1))
    // a nullable collection is as supported as the collection (Q199, ADR-0019): its key type is still checked
    val nullableByDouble: Map<Double, Int>? = null
    println(nullableByDouble)
}
