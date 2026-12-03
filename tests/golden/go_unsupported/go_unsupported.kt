import go.bytes.*
import go.sync.atomic.*

fun main() {
    // a class as the type argument of a generic Go type: Kotlin holds the struct as a pointer, Go instantiates it by value (Q159), so it is reported, not guessed
    val p = Pointer<Buffer>()
    println(p)
}
