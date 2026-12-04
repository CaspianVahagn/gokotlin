import go.sync.atomic.*

fun main() {
    // P-47: a pointer to a primitive that Kotlin has no counterpart for (`*int32`) is reported with its reason; `atomic.Int32` is the typed form
    val n: Int? = 1
    println(addInt32(n, 2))
}
