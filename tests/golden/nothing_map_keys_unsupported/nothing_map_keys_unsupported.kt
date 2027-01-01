// P-870: a map with the key type `Nothing` is refused once for each declaration, not for its type and for the call that makes it.
fun f(m: Map<Nothing, Int>) = m.size
class H { val m = mutableMapOf<Nothing, String>() }
fun main() {
    println(mapOf<Nothing, Nothing>())
    val t: Map<Nothing, Int> = emptyMap()
    println(t.size)
    println(f(emptyMap()))
    println(H().m.size)
    println(mapOf<Nothing, Int>().toList())
    println(mapOf<Nothing, Int>() + mapOf<Nothing, Int>())
    println(buildMap<Nothing, Int> { })
}
