// Q200: `getOrZero` is a helper of the stdlib's inline functions (package gokotlin.internal), not part of kotlin.collections.
fun main() {
    val m = mapOf(1 to 2)
    println(m.getOrZero(1))
}
