import kotlin.random.Random
fun main() {
    val p = Random
    val g: (Int) -> Int = p::nextInt
    println(g(1))
    val h: (Int) -> Int = Random::nextInt
    println(h(1))
    println(listOf(1, 1).map(Random::nextInt))
    val b: () -> Int = p::nextInt
    println(b() == b())
}
