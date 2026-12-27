// P-662: the same for the functions of a sequence and for lazy.

fun top(x: Int) { println("top$x") }
class A { fun m(s: String) { println("m$s") } }
fun main() {
    println(sequenceOf(1, 2).map { println(it) }.toList())
    sequenceOf(1, 2).map { println(it) }.forEach { println(it) }
    println(sequenceOf(1, 2).map(::top).count())
    println(sequenceOf("a").map(A()::m).toList())
    println(sequenceOf(1, 2, 3).map { if (it == 2) return@map; println("n$it") }.toList().size)
    println(sequenceOf(1, 2).mapIndexed { i, x -> println(i + x) }.toList())
    println(sequenceOf(1, 2).zip(sequenceOf(3, 4)) { a, b -> println(a * b) }.toList())
    println(sequenceOf(1, 2, 3).zipWithNext { a, b -> println(a - b) }.toList())
    println(sequenceOf(1, 2).map { println(it) }.map { 3 }.toList())
    println(sequenceOf(1, 2).map { println(it) }.map { u -> u }.toList())
    println(sequenceOf(1, 2).map { println(it) }.onEach { println("e") }.first())
    println(sequenceOf(1, 2, 3).chunked(2) { println(it) }.toList())
    println(sequenceOf(1, 2, 3).windowed(2) { println(it) }.count())
    println(sequenceOf(1, 2, 3).flatMap { listOf(it, it) }.map { println(it) }.toList().size)
    val lzz = lazy { println("lazy") }; val lz = lzz.value
    println(lz); lz
    val l2 = lazy { println("lazy2") }
    l2.value; println(l2.value)
    val v = { x: Int -> println("v$x") }
    println(sequenceOf(1, 2).map(v).toList())
    sequence { yield(1); yield(2) }.map { println(it) }.toList()
    println(generateSequence(1) { if (it < 3) it + 1 else null }.map { println(it) }.toList())
    println(sequenceOf(1, 2).map { println(it) }.toList() == listOf(Unit, Unit))
    println(listOf(3, 4).asSequence().map { println(it) }.filter { it == Unit }.count())
    println(listOf(3, 4).asSequence().map { println(it) }.count())
    for (u in sequenceOf(1).map { println(it) }) println(u)
    println(sequenceOf(1, 2).map { println(it) }.joinToString())
    println(sequenceOf(1, 2).map { println(it) }.fold(0) { a, _ -> a + 1 })
    println(sequenceOf(1, 2).map { println(it) }.zip(sequenceOf(1, 2)).toList())
    println(runCatching { sequenceOf(1).map { if (it > 0) error("no") }.toList() }.isFailure)
}
