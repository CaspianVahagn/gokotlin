import go.bytes.*
import go.math.bits.*
import go.sync.atomic.*

fun main() {
    // Go generics, results that need a conversion each and types that no conversion handles are reported, not guessed
    val p = Pointer<String>()
    println(p)
    val (hi, lo) = mul32(3u, 4u)
    println("$hi $lo")
    val j = join(listOf(), listOf())
    println(j.size)
}
