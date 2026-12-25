// P-513: the wider lookups are Kotlin's `@OnlyInputTypes` ones: an element that the collection cannot hold in any type of the call is an error, not a `contains` of `Any`.
fun main() {
    println("a" in listOf(1))
    println(listOf(1).indexOf("a"))
}
