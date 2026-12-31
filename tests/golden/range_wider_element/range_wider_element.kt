// P-862: a loop over a range whose variable has a wider type
fun show(x: Any?) = println("$x ${x is Int} ${x is Long}")
fun main() {
    val a: Iterable<Any> = 1..3

    for (x: Any in 1..2) show(x)
    for (x: Int? in 1..2) { println(x == null); println((x ?: 0) + 1) }
    for (x: Comparable<*> in 'a'..'b') println(x)
    for (x: Number in 1L..2L) println(x.toInt() + 1)
    for (x: Any in 3 downTo 1) { val f = { x }; println(f()); if (x == 2) break }
    for (x: Any in 1..Int.MAX_VALUE) { if (x is Int && x > 2) break; println(x) }
    val out = mutableListOf<Any>(); for (x: Any in 1..2) out.add(x); println(out)
    val o2 = mutableListOf<Int?>(); for (x: Int? in 1..2) o2.add(x); println(o2)
    println(listOf(1, 2).flatMap<Int, Any> { 1..it })
    println(listOf(1, 2).flatMap<Int, Int?> { 1..it })
    println(a.map { it.toString() + "!" }); println(a.toList()); println(a.count())
    for (x: Any in 1..2) when (x) { is Int -> println("int $x"); else -> println("other") }
}
